package pers.roinflam.carianstyle.enchantment;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentEventHandler;
import pers.roinflam.carianstyle.event.PlayerEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.block.light.HideLight;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.init.CarianStyleBlocks;
import pers.roinflam.carianstyle.tileentity.MoveLight;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.PlayerTickEvent;

// 护甲扫描按 RESCAN_INTERVAL 缓存：多数人没这个附魔，每 tick 解析四件护甲的附魔 NBT 太浪费，晚一秒亮看不出来。
// 放方块这段不能降频：MoveLight 存在超过 1 tick 就自己移除，靠每 tick retime() 续着，降频会一闪一闪。
@AutoRegisterEnchantment(id = "starlight", category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL, rarity = EnchantmentRarity.UNCOMMON, type = EnchantType.ARMOR, slots = {EnchantSlot.HEAD, EnchantSlot.CHEST, EnchantSlot.LEGS, EnchantSlot.FEET})
@EventBusSubscriber
public class EnchantmentStarlight extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.starlight.desc，描述里的数是写死的

    private static final String VALUE_ID = "starlight";

    private static final EnchantmentValues.Handle RESCAN_INTERVAL =
            EnchantmentValues.define(VALUE_ID, "rescan_interval",
                    20, 1, 200);

    private static final EnchantmentValues.Handle BRIGHTNESS_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "brightness_per_level",
                    3, 1, 15);

    private static final EnchantmentValues.Handle MAX_BRIGHTNESS =
            EnchantmentValues.define(VALUE_ID, "max_brightness",
                    15, 1, 15);


    // 不带 UPDATE_NEIGHBORS：走路时每 tick 放一个新光源，带上的话跑过红石旁边会一直触发重算
    private static final int LIGHT_BLOCK_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    // 混合端上插件可能从别的线程触发登出事件
    private static final Map<UUID, ArmorScanCache> SCAN_CACHE = new ConcurrentHashMap<>();

    public EnchantmentStarlight() {
        super(EnchantmentCategory.ARMOR, new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET});
    }

    private static final class ArmorScanCache {

        private int brightness;

        // 初值取 RESCAN_INTERVAL，第一次 tick 就扫，不先按没装备算一秒
        private int ticksSinceScan = RESCAN_INTERVAL.getInt();

        private int brightness(@NotNull Player player, @NotNull Enchantment starlight) {
            ticksSinceScan++;
            if (ticksSinceScan < RESCAN_INTERVAL.getInt()) {
                return brightness;
            }
            ticksSinceScan = 0;

            int totalLevel = 0;
            for (ItemStack armor : player.getArmorSlots()) {
                if (!armor.isEmpty()) {
                    totalLevel += EnchantmentHelper.getItemEnchantmentLevel(starlight, armor);
                }
            }
            brightness = Math.min(decayLevel(starlight, totalLevel) * BRIGHTNESS_PER_LEVEL.getInt(), MAX_BRIGHTNESS.getInt());
            return brightness;
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(@NotNull PlayerTickEvent.Pre evt) {
        if (evt.getEntity().level().isClientSide) return;

        Player entity = evt.getEntity();
        if (!EnchantmentEventHandler.hasTickEnchantments(entity)) return;
        Enchantment starlight = EnchantmentRegistry.getEnchantmentByClass(EnchantmentStarlight.class);
        // 自己的护甲扫描不看禁用名单，这里补上，禁用了就不发光
        if (starlight == null || EnchantmentBase.isEnchantmentDisabled(starlight)) return;

        ArmorScanCache cache = SCAN_CACHE.computeIfAbsent(entity.getUUID(), uuid -> new ArmorScanCache());
        int brightness = cache.brightness(entity, starlight);
        if (brightness <= 0) return;

        Level world = entity.level();
        int blockX = Mth.floor(entity.getX());
        int blockY = Mth.floor(entity.getY() - 0.2D);
        int blockZ = Mth.floor(entity.getZ());
        BlockPos blockPos = new BlockPos(blockX, blockY + 1, blockZ);
        // 刚传送、刚上线时脚下区块可能还没加载完，这时 isEmptyBlock 会在主线程上同步加载（甚至生成）区块；先跳过，区块好了下个 tick 再放
        if (world instanceof ServerLevel serverLevel && serverLevel.getServer().isSameThread()
                && serverLevel.getChunkSource().getChunkNow(blockX >> 4, blockZ >> 4) == null) return;
        if (!world.isEmptyBlock(blockPos)) return;
        BlockState lightState = CarianStyleBlocks.HIDE_LIGHT.get().defaultBlockState().setValue(HideLight.LEVEL, brightness);
        if (world.getBlockEntity(blockPos) instanceof MoveLight moveLight) {
            // 同种方块改状态不会重建方块实体，脚下这格直接换亮度
            if (world.getBlockState(blockPos) != lightState) {
                world.setBlock(blockPos, lightState, LIGHT_BLOCK_FLAGS);
            }
            moveLight.retime();
            return;
        }
        else if (world.getBlockState(blockPos).getBlock() instanceof HideLight) { world.removeBlock(blockPos, false); }
        world.setBlock(blockPos, lightState, LIGHT_BLOCK_FLAGS);
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(@NotNull PlayerEvent.PlayerLoggedOutEvent evt) {
        SCAN_CACHE.remove(evt.getEntity().getUUID());
    }

    @Override public int getMinCost(int l) { return (int)((23 + (l - 1) * 9) * ConfigLoader.enchantingDifficulty); }
    @Override public int getMaxCost(int l) { return getMinCost(l) + 50; }
}
