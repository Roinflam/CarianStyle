package pers.roinflam.carianstyle.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

import java.nio.file.Path;

// common 需要加载器的东西只经这里取，不直接 import 加载器的类；
// 平台调 common 的（入口、配置登记、事件转发）直接调静态方法，不进接口。
public interface Platform {

    // 单人游戏的内置服务端也算客户端进程
    boolean isClient();

    boolean isDevelopment();

    Path configDir();

    boolean isFakePlayer(ServerPlayer player);

    // 末影龙这类多部位生物，伤害要转给本体才算数
    Entity partParent(Entity entity);

    CompoundTag persistentData(Entity entity);

    // 不真的破坏；领地、保护类模组在这一步拒绝就返回 false
    boolean probeBlockBreak(Level level, BlockPos pos, BlockState state, Player player);

    // 不含 playerWillDestroy：调用方先调原版的 Block#playerWillDestroy，这里只做移除那一步；移除后的 destroy、掉落也由调用方做。
    // 1.20.1 Forge 的 onDestroyedByPlayer 默认实现还会再调一次 playerWillDestroy。
    boolean destroyByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                            boolean willHarvest, FluidState fluid);

    // Forge 上 playerDestroy 不放经验，这里按 getExpDrop 放一半（精准采集按 0 算）；Fabric 上原版已经放过全额，减半由 popExperience 的 mixin 按标记做。
    // 只有 1.20.1 有这个方法，1.21.1 两个平台都走 BlockDropsEvent。
    void popChainBreakExperience(BlockState state, ServerLevel level, BlockPos pos, int fortuneLevel);

    // 铁砧合书时问。Forge 调物品自己的判断，Fabric 一律收
    boolean isBookEnchantable(ItemStack stack, ItemStack book);

    // Forge 调按物品堆的版本（模组物品可以覆写），Fabric 读物品上的值
    int getEnchantmentValue(ItemStack stack);

    // 同一类型每次返回同一个对象。
    // Fabric 上原版枚举扩展不了，一律给 BREAKABLE，真正的判定由本模组附魔的 canApplyAtEnchantingTable 做。
    EnchantmentCategory hostCategory(CustomEnchantCategory type);

    // Forge 照默认实现交给物品判断，custom 不用看（category 已经是扩展出来的枚举）；Fabric 上 custom 不为 null 就按它判，否则按 category。
    boolean defaultTableCheck(Enchantment enchantment, ItemStack stack, CustomEnchantCategory custom);

    // Forge 调附魔自己的同名方法，别的模组覆写的照旧算；Fabric 对其余附魔按 category 判
    boolean canApplyAtEnchantingTable(Enchantment enchantment, ItemStack stack);

    // Forge 调附魔自己的同名方法，Fabric 上其余附魔一律可以
    boolean isAllowedOnBooks(Enchantment enchantment);
}
