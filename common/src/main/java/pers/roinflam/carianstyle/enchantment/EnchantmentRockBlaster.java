package pers.roinflam.carianstyle.enchantment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import pers.roinflam.carianstyle.event.BlockEvent;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.init.CarianStyleEnchantments;
import pers.roinflam.carianstyle.platform.Services;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

import java.util.*;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@AutoRegisterEnchantment(
        id = "rock_blaster",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.RARE,
        // 用 PICKAXE 不用 DIGGER：DIGGER 连斧、锹、锄都算，onBreak 只认 PickaxeItem，附上去也没用
        customType = "PICKAXE",
        slots = {EnchantSlot.MAINHAND},
        forceTreasure = true,
        conflictsWith = {}
)
@EventBusSubscriber
public class EnchantmentRockBlaster extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.rock_blaster.desc，描述里的数是写死的

    private static final String VALUE_ID = "rock_blaster";

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);


    private static Enchantment cachedEnchantment = null;

    // 范围破坏发出的子 BreakEvent 会再进 onBreak，不拦会层层连带、指数级爆炸
    private static final ThreadLocal<Set<Long>> processingBlocks =
            ThreadLocal.withInitial(HashSet::new);

    private static final int[] DX = {1, -1, 0, 0, 0, 0};
    private static final int[] DY = {0, 0, 1, -1, 0, 0};
    private static final int[] DZ = {0, 0, 0, 0, 1, -1};

    // 开了 rockBlasterSuppressCommonDrops 时这些不掉落，大范围挖掘的掉落物实体太多会卡
    private static final Set<String> COMMON_STONE_IDS = Set.of(
            "minecraft:stone",
            "minecraft:cobblestone",
            "minecraft:deepslate",
            "minecraft:cobbled_deepslate",
            "minecraft:granite",
            "minecraft:diorite",
            "minecraft:andesite",
            "minecraft:tuff",
            "minecraft:calcite",
            "minecraft:smooth_basalt",
            "minecraft:gravel",
            "minecraft:netherrack",
            "minecraft:basalt",
            "minecraft:blackstone",
            "minecraft:end_stone"
    );

    public EnchantmentRockBlaster() {
        super(CarianStyleEnchantments.getCustomEnchantmentCategory("PICKAXE"),
                new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    private static long encodeXYZ(int x, int y, int z) {
        return BlockPos.asLong(x, y, z);
    }

    private static List<BlockPos> findConnectedBlocks(
            Level world, BlockPos center, Block targetBlock, int maxRadius) {

        List<BlockPos> result = new ArrayList<>();

        Set<Long> visited = new HashSet<>();

        Queue<int[]> queue = new ArrayDeque<>();

        int cx = center.getX();
        int cy = center.getY();
        int cz = center.getZ();

        visited.add(encodeXYZ(cx, cy, cz));
        queue.add(new int[]{cx, cy, cz});

        BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();

        while (!queue.isEmpty()) {
            int[] current = queue.poll();
            int curX = current[0];
            int curY = current[1];
            int curZ = current[2];

            for (int i = 0; i < 6; i++) {
                int nx = curX + DX[i];
                int ny = curY + DY[i];
                int nz = curZ + DZ[i];

                if (Math.abs(nx - cx) > maxRadius ||
                        Math.abs(ny - cy) > maxRadius ||
                        Math.abs(nz - cz) > maxRadius) {
                    continue;
                }

                long encoded = encodeXYZ(nx, ny, nz);
                if (visited.contains(encoded)) {
                    continue;
                }
                visited.add(encoded);

                mutablePos.set(nx, ny, nz);
                if (world.getBlockState(mutablePos).getBlock().equals(targetBlock)) {
                    result.add(new BlockPos(nx, ny, nz));
                    queue.add(new int[]{nx, ny, nz});
                }
            }
        }

        return result;
    }

    private static boolean shouldSuppressDrop(Block block) {
        if (!ConfigLoader.rockBlasterSuppressCommonDrops) {
            return false;
        }
        net.minecraft.resources.ResourceLocation key = BuiltInRegistries.BLOCK.getKey(block);
        return key != null && COMMON_STONE_IDS.contains(key.toString());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(@NotNull BlockEvent.BreakEvent evt) {
        if (evt.getPlayer().level().isClientSide) {
            return;
        }

        Set<Long> processing = processingBlocks.get();
        BlockPos centerPos = evt.getPos();
        long centerEncoded = encodeXYZ(centerPos.getX(), centerPos.getY(), centerPos.getZ());
        if (processing.contains(centerEncoded)) {
            return;
        }

        Player player = evt.getPlayer();
        boolean handDig = RockBlasterDigScope.isHandDig(player, centerPos);
        if (!handDig && ConfigLoader.rockBlasterDirectDigOnly) {
            return;
        }
        InteractionHand hand = player.getUsedItemHand();
        if (hand == null) {
            return;
        }

        ItemStack tool = player.getItemInHand(hand);
        if (tool.isEmpty() || !(tool.getItem() instanceof PickaxeItem)) {
            return;
        }

        if (cachedEnchantment == null) {
            cachedEnchantment = EnchantmentRegistry.getEnchantmentByClass(EnchantmentRockBlaster.class);
        }
        if (cachedEnchantment == null) {
            return;
        }

        int level = EnchantmentHelper.getItemEnchantmentLevel(cachedEnchantment, tool);

        level = applyLevelLimit(cachedEnchantment, level, LEVEL_CAP.getInt());

        if (level <= 0) {
            return;
        }

        // 中心那一格的耐久由原版在事件之后扣，只剩 1 点时放行就会把镐挖坏
        boolean isDamageable = tool.isDamageableItem() && !player.getAbilities().instabuild;
        if (isDamageable && tool.getDamageValue() >= tool.getMaxDamage() - 1) {
            evt.setCanceled(true);
            return;
        }

        int radius = Math.min(level, ConfigLoader.rockBlasterMaxRange);
        if (handDig) {
            // 同一格可能先收到别的模组的探测事件，方块种类以世界里那一格为准
            Block targetBlock = player.level().getBlockState(centerPos).getBlock();
            RockBlasterDigScope.defer(() -> breakConnected(player, hand, tool, centerPos, targetBlock, radius, true));
        } else {
            // 关掉「仅响应亲手挖掘」后，别处发来的破坏事件照旧当场连带
            breakConnected(player, hand, tool, centerPos, evt.getState().getBlock(), radius, false);
        }
    }

    private static void breakConnected(Player player, InteractionHand hand, ItemStack tool, BlockPos centerPos,
                                       Block targetBlock, int radius, boolean afterCenter) {
        Level world = player.level();
        if (afterCenter) {
            // 挖中心那一格时，别的模组可能把手上的镐换成了新的一份，按现在手上的算
            tool = player.getItemInHand(hand);
            if (tool.isEmpty() || !(tool.getItem() instanceof PickaxeItem)
                    || EnchantmentHelper.getItemEnchantmentLevel(cachedEnchantment, tool) <= 0) {
                return;
            }
            // destroyBlock 在方块拒绝被移除时也返回 true
            if (world.getBlockState(centerPos).is(targetBlock)) {
                return;
            }
        }
        boolean isDamageable = tool.isDamageableItem() && !player.getAbilities().instabuild;
        // 中心那一格的耐久还没扣时多留 1 点给它
        int reserve = afterCenter ? 1 : 2;

        ServerLevel serverLevel = null;
        if (world instanceof ServerLevel sl) {
            serverLevel = sl;
        } else if (!player.getAbilities().instabuild) {
            return;
        }

        List<BlockPos> targets = RockBlasterDigScope.limitPerTick(world.getServer(), player, ConfigLoader.rockBlasterMaxRange,
                findConnectedBlocks(world, centerPos, targetBlock, radius));

        if (targets.isEmpty()) {
            return;
        }

        ItemStack pick = tool;
        int fortuneLevel = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.BLOCK_FORTUNE, pick);

        boolean suppressDrop = shouldSuppressDrop(targetBlock);

        Set<Long> processing = processingBlocks.get();
        for (BlockPos pos : targets) {

            if (isDamageable && pick.getDamageValue() >= pick.getMaxDamage() - reserve) {
                return;
            }

            long encoded = encodeXYZ(pos.getX(), pos.getY(), pos.getZ());

            processing.add(encoded);
            try {
                BlockState blockState = world.getBlockState(pos);
                Block block = blockState.getBlock();

                // 二次校验，防止 BFS 之后方块已被其他逻辑移除
                if (!block.equals(targetBlock)) {
                    continue;
                }

                if (serverLevel != null && !mayBreak(serverLevel, pos, blockState, player)) {
                    continue;
                }

                if (!player.getAbilities().instabuild) {
                    // 方块实体要在拆之前取，拆完就没了，背包、存储器这类靠它带内容物的会掉出空的
                    BlockEntity blockEntity = world.getBlockEntity(pos);
                    block.playerWillDestroy(world, pos, blockState, player);

                    // willHarvest 参数：抑制掉落时传 false，阻止方块保留状态给后续掉落逻辑
                    if (Services.platform().destroyByPlayer(blockState, world, pos, player, !suppressDrop, world.getFluidState(pos))) {
                        block.destroy(world, pos, blockState);

                        if (!suppressDrop) {
                            // 连带挖的经验减半，不然范围挖掘拿的经验太多
                            block.playerDestroy(world, player, pos, blockState, blockEntity, pick);
                            Services.platform().popChainBreakExperience(blockState, serverLevel, pos, fortuneLevel);
                        }

                        if (isDamageable) {
                            pick.hurtAndBreak(1, player, (p) -> p.broadcastBreakEvent(hand));
                        }
                    }
                } else {
                    world.destroyBlock(pos, false);
                }
            } finally {
                processing.remove(encoded);
            }
        }
    }

    // 只有中心那一格过了原版的权限检查，连带的可能越过领地边界，所以每格以玩家身份再问一遍。
    // 发事件时临时清空拿镐的手，别的范围挖掘监听器见空手就不再连带，领地模组只看玩家和位置照样拦得住；直接改背包格，免得触发换装备的事件和音效。
    private static boolean mayBreak(ServerLevel level, BlockPos pos, BlockState state, Player player) {
        Inventory inventory = player.getInventory();
        boolean mainHand = player.getUsedItemHand() == InteractionHand.MAIN_HAND;
        int slot = inventory.selected;
        ItemStack held = mainHand ? inventory.items.get(slot) : inventory.offhand.get(0);
        if (mainHand) {
            inventory.items.set(slot, ItemStack.EMPTY);
        } else {
            inventory.offhand.set(0, ItemStack.EMPTY);
        }
        try {
            return Services.platform().probeBlockBreak(level, pos, state, player);
        } finally {
            if (mainHand) {
                inventory.items.set(slot, held);
            } else {
                inventory.offhand.set(0, held);
            }
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((30 + (enchantmentLevel - 1) * 35) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }

    @Override
    protected boolean checkCompatibility(@NotNull Enchantment ench) {
        return super.checkCompatibility(ench) && !ench.equals(Enchantments.UNBREAKING);
    }
}
