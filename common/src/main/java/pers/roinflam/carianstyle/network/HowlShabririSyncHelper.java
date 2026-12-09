package pers.roinflam.carianstyle.network;

import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttribute;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeManager;

import javax.annotation.Nonnull;

// 嘶吼是 DynamicAttribute 不是 MobEffect，客户端那份 ENTITY_ATTRIBUTES 恒为空；同步协议不带数值，所以一层占一个序列号，不用另加包。
// amplifier 是 0~5 共 6 档（首次 0，每次 +1 封顶 5），比语言文件写的「至多 5 层」多一层；附魔那边改封顶时 HOWL_MAX_AMPLIFIER 要一起改。
// 挂在 DynamicAttributes 静态块的 onApplied / onRemoved 回调上，叠层、覆盖、过期、死亡都走得到。
// triggerOnRemoved 时机不一致：覆盖时实例还在列表里，过期时已经删了，所以移除不查层数、6 档全清；onApplied 在 instances.add 之后，查得到。
public final class HowlShabririSyncHelper {

    // 嘶吼占 13~18；1~12 已被火焰、隐身、猩红腐败、重力力场、冻伤、出血、切腹、睡眠、噩兆、时间逆转占了
    public static final int HOWL_SERIAL_BASE = 13;

    // 跟 EnchantmentHowlShabriri 里 Math.min(currentAmplifier + 1, 5) 的封顶一致，那边改了这里要一起改
    public static final int HOWL_MAX_AMPLIFIER = 5;

    public static final int HOWL_TIER_COUNT = HOWL_MAX_AMPLIFIER + 1;

    private HowlShabririSyncHelper() {
    }

    public static int serialFor(int amplifier) {
        return HOWL_SERIAL_BASE + amplifier;
    }

    // 先清其余 5 档再加当前：万一以后 onRemoved 被哪条早退分支跳过，只加不清会同时挂两档，渲染读错层数
    public static void onApplied(@Nonnull LivingEntity entity, @Nonnull DynamicAttribute attribute) {
        if (entity.level().isClientSide()) {
            return;
        }

        // onApplied 在 instances.add 之后触发，这里拿得到新值
        int amplifier = DynamicAttributeManager.getAmplifier(entity, attribute);
        if (amplifier < 0) {
            clearAllTiers(entity);
            return;
        }
        if (amplifier > HOWL_MAX_AMPLIFIER) {
            amplifier = HOWL_MAX_AMPLIFIER;
        }

        for (int i = 0; i < HOWL_TIER_COUNT; i++) {
            if (i != amplifier) {
                ClientSyncEffectManager.removeEntity(entity, serialFor(i));
            }
        }
        ClientSyncEffectManager.addEntity(entity, serialFor(amplifier));
    }

    public static void onRemoved(@Nonnull LivingEntity entity, @Nonnull DynamicAttribute attribute) {
        if (entity.level().isClientSide()) {
            return;
        }
        clearAllTiers(entity);
    }

    private static void clearAllTiers(@Nonnull LivingEntity entity) {
        for (int i = 0; i < HOWL_TIER_COUNT; i++) {
            ClientSyncEffectManager.removeEntity(entity, serialFor(i));
        }
    }
}
