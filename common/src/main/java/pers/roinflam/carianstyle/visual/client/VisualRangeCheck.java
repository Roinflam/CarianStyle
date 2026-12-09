package pers.roinflam.carianstyle.visual.client;

import pers.roinflam.carianstyle.utils.util.LogUtil;

import javax.annotation.Nonnull;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

// QUERY_RANGE 必须 ≥ 各使用方的 CULL（辉剑对 PROJECTILE_QUERY_RANGE），SCAN_RANGE 必须 ≥ 光环的 RENDER_CULL；
// 超出的那段实体根本拿不到，特效静默消失，所以启动时查一遍。用反射读私有的 CULL，编译期常量在 class 文件里仍带 ConstantValue。
// 只记日志不抛异常：范围写错只是远处不显示，抛异常是客户端起不来。新渲染器用了共享查询就加进 LIVING_QUERY_CONSUMERS 或 PROJECTILE_QUERY_CONSUMERS。
public final class VisualRangeCheck {

    private static final String FIELD_CULL = "CULL";

    private static final String FIELD_RENDER_CULL = "RENDER_CULL";

    private static final String FIELD_SCAN_RANGE = "SCAN_RANGE";

    private static final Class<?>[] LIVING_QUERY_CONSUMERS = {
            BadOmenRenderer.class,
            CalamityRenderer.class,
            CarianRetaliationRenderer.class,
            DaedicarWoeRenderer.class,
            DarkMoonRenderer.class,
            FrostbiteMistRenderer.class,
            GoldenTreeBlessingRenderer.class,
            GravitasDistortionRenderer.class,
            HemorrhageBloodRenderer.class,
            HowlShabririRenderer.class,
            IncisionRenderer.class,
            ScarletRotMistRenderer.class,
            SleepRenderer.class,
            TimeReversalRenderer.class
    };

    private static final Class<?>[] PROJECTILE_QUERY_CONSUMERS = {
            GlintbladesEffectRenderer.class
    };

    private static boolean checked = false;

    private VisualRangeCheck() {
    }

    // 在 FMLClientSetupEvent 里调一次；不抛任何异常，反射失败、字段改名都只记日志，不能因为一个防呆检查让客户端起不来
    public static void validate() {
        if (checked) {
            return;
        }
        checked = true;

        List<String> violations = new ArrayList<>();

        for (Class<?> consumer : LIVING_QUERY_CONSUMERS) {
            checkCull(consumer, FIELD_CULL,
                    SharedEntityQuery.QUERY_RANGE, "SharedEntityQuery.QUERY_RANGE", violations);
        }

        for (Class<?> consumer : PROJECTILE_QUERY_CONSUMERS) {
            checkCull(consumer, FIELD_CULL,
                    SharedEntityQuery.PROJECTILE_QUERY_RANGE, "SharedEntityQuery.PROJECTILE_QUERY_RANGE", violations);
        }

        // 上限也是私有常量，读不到就跳过这一条（readDouble 里已记过警告）
        Double scanRange = readDouble(AuraScanner.class, FIELD_SCAN_RANGE);
        if (scanRange != null) {
            checkCull(AuraGroundRenderer.class, FIELD_RENDER_CULL,
                    scanRange, "AuraScanner.SCAN_RANGE", violations);
        }

        report(violations);
    }

    private static void checkCull(@Nonnull Class<?> owner, @Nonnull String fieldName,
                                  double limit, @Nonnull String limitName,
                                  @Nonnull List<String> violations) {
        Double cull = readDouble(owner, fieldName);
        if (cull == null) {
            // 字段不存在 / 被改名：readDouble 里已记警告，这里不再重复
            return;
        }
        if (cull > limit) {
            violations.add(String.format(
                    "%s.%s = %.1f 格，超过了 %s = %.1f 格，超出的 %.1f 格范围内实体不会进入查询结果，特效将不显示",
                    owner.getSimpleName(), fieldName, cull, limitName, limit, cull - limit));
        }
    }

    private static Double readDouble(@Nonnull Class<?> owner, @Nonnull String fieldName) {
        try {
            Field field = owner.getDeclaredField(fieldName);
            field.setAccessible(true);
            return field.getDouble(null);
        } catch (NoSuchFieldException e) {
            LogUtil.warn("视觉范围自检：%s 中找不到常量 %s，该项契约已跳过（字段被改名或删除时请同步更新 VisualRangeCheck）",
                    owner.getSimpleName(), fieldName);
            return null;
        } catch (Exception e) {
            LogUtil.warn("视觉范围自检：读取 %s.%s 失败，该项契约已跳过（%s）",
                    owner.getSimpleName(), fieldName, e.getClass().getSimpleName());
            return null;
        }
    }

    private static void report(@Nonnull List<String> violations) {
        if (violations.isEmpty()) {
            LogUtil.debug("视觉范围自检通过：共享查询与光环扫描的范围契约均满足");
            return;
        }
        LogUtil.separator();
        LogUtil.error("视觉范围自检发现 %d 处范围契约违规，对应特效在远距离将静默消失：", violations.size());
        for (String violation : violations) {
            LogUtil.error("  - " + violation);
        }
        LogUtil.error("修复方式：调大对应的查询 / 扫描范围常量，或调小渲染器的裁剪常量，使前者 >= 后者");
        LogUtil.separator();
    }
}
