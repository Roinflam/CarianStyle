package pers.roinflam.carianstyle.visual;

import net.minecraft.world.item.enchantment.Enchantment;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.enchantment.recollect.EnchantmentTimeReversal;

// 储存伤害没有上限，max 只能填 0，硬编一个上限会让人以为存够了。
// 逆转那 5 秒里和 CarianStyleStackDisplays 的冷却项同屏，所以名字和配色都分开。
public final class CarianStyleTimeReversalDisplay {

    public static final int TIME_REVERSAL_STORED = 23;

    // 要和 EnchantmentTimeReversal.REVERSAL_DAMAGE_KEY 一字不差，对不上不会报错，只是永远读不到
    private static final String REVERSAL_DAMAGE_KEY = "time_reversal_damage";

    private static final String STORED_NAME_KEY = "carianstyle.hud.time_reversal_stored";

    private static final int STORED_COLOR = 0xF0E0B0;

    // 重复 register 会抛 IllegalArgumentException，打断整个 setup
    private static boolean initialized = false;

    private CarianStyleTimeReversalDisplay() {
    }

    // 要在主线程上调：StackDisplayRegistry 里是普通集合，不能并发写
    public static void register() {
        if (initialized) {
            return;
        }
        initialized = true;

        StackDisplayRegistry.register(
                TIME_REVERSAL_STORED,
                new StackDisplayRegistry.Info(STORED_NAME_KEY, STORED_COLOR),
                (player, ctx) -> {
                    Enchantment timeReversal = resolveTimeReversal();
                    if (timeReversal == null || ctx.armorMaxLevel(timeReversal) <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    Float stored = EnchantmentDataManager.getData(REVERSAL_DAMAGE_KEY, player.getUUID());
                    if (stored == null || stored <= 0f) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(Math.round(stored), 0);
                });
    }

    private static Enchantment resolveTimeReversal() {
        return EnchantmentRegistry.getEnchantmentByClass(EnchantmentTimeReversal.class);
    }
}
