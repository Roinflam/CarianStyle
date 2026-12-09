package pers.roinflam.carianstyle.utils.util;

import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

// 新加的 AOE 附魔走这里：半径封顶，等级直接当半径时高等级能扫出几百格；命中数封顶，密集怪物里一次触发几千条 hurt 事件链会让 Watchdog 判定卡死。
// ReentrancyGuard 挡住 AOE 造成的伤害又触发同一个 AOE 的级联。
public final class AoeHelper {

    // 和多数附魔现有的 MAX_TARGETS 一致；每个目标处理得贵（比如各挂一个持续任务）就传小一点
    public static final int DEFAULT_MAX_TARGETS = 20;

    // 和多数 AOE 附魔一致；只放特效的半径可以更大，伤害判定别超过它
    public static final double DEFAULT_MAX_RADIUS = 10.0;

    private AoeHelper() {
    }

    // 圆柱判定（水平圆、垂直 ±R），和其余 AOE 的口径一致；不会自动排除 center，要排除写在 filter 里
    public static <T extends LivingEntity> int forEachNearby(
            @Nonnull LivingEntity center,
            @Nonnull Class<T> clazz,
            double desiredRadius,
            double maxRadius,
            int maxTargets,
            @Nullable Predicate<? super T> filter,
            @Nonnull Consumer<? super T> action) {

        double radius = clampRadius(desiredRadius, maxRadius);
        if (radius <= 0 || maxTargets <= 0) {
            return 0;
        }

        List<T> targets = EntityUtil.getNearbyEntities(clazz, center, radius, filter);
        if (targets.isEmpty()) {
            return 0;
        }

        int hitCount = 0;
        for (T target : targets) {
            if (hitCount >= maxTargets) {
                break;
            }
            action.accept(target);
            hitCount++;
        }
        return hitCount;
    }

    public static <T extends LivingEntity> int forEachNearby(
            @Nonnull LivingEntity center,
            @Nonnull Class<T> clazz,
            double desiredRadius,
            @Nullable Predicate<? super T> filter,
            @Nonnull Consumer<? super T> action) {
        return forEachNearby(center, clazz, desiredRadius,
                DEFAULT_MAX_RADIUS, DEFAULT_MAX_TARGETS, filter, action);
    }

    // 等级 × 系数先过一遍这里，伤害判定和特效半径用同一个值，看到多大就打多大
    public static double clampRadius(double desired, double max) {
        if (desired <= 0) {
            return 0;
        }
        return Math.min(desired, max);
    }

    // 每个附魔各持一份 static final，互不影响。
    // run 用 try-finally 复位，hurt 抛异常也不会让标记滞留、附魔从此失效。
    public static final class ReentrancyGuard {

        private final ThreadLocal<Boolean> active = ThreadLocal.withInitial(() -> Boolean.FALSE);

        public boolean isActive() {
            return active.get();
        }

        public void run(@Nonnull Runnable action) {
            if (active.get()) {
                return;
            }
            active.set(Boolean.TRUE);
            try {
                action.run();
            } finally {
                active.set(Boolean.FALSE);
            }
        }
    }
}
