package pers.roinflam.carianstyle.handler;

import com.mojang.logging.LogUtils;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

// CraftBukkit 系服务端在 tickEffects 期间调 addEffect 只入队、循环后重放，重放会再从 m_147207_ 的 HEAD 进 MixinEffectModifier；
// 入队那次也改的话同一个效果会被 IEffectModifier 改两次，所以 isTickingEffects 为 true 时原样返回，留给重放那次改
// 不反过来（入队时改、重放时跳过）：重放时标志已是 false，分不出它和普通调用，要么注入重放循环（单机没有这段，会崩），要么多一张身份表
// 只按名字反射查字段，不 @Shadow；还要有 addEffectCause 静态字段（只核实过 3 参重载经它转调 m_147207_ 的结构），认不出就退回修复前行为
final class BukkitTickingEffectsProbe {

    private static final Logger LOGGER = LogUtils.getLogger();

    // null 表示没有这套入队机制（原版 Forge）、结构认不出或探测失败
    @Nullable
    private static final MethodHandle IS_TICKING_EFFECTS = resolve();

    private BukkitTickingEffectsProbe() {
    }

    static boolean isTickingEffects(@NotNull LivingEntity entity) {
        MethodHandle getter = IS_TICKING_EFFECTS;
        if (getter == null) {
            return false;
        }
        try {
            return (boolean) getter.invokeExact(entity);
        } catch (Throwable t) {
            // 只可能是类型不符之类的意外，当作不在 tick，退回修复前行为
            return false;
        }
    }

    @Nullable
    private static MethodHandle resolve() {
        final Field flag;
        try {
            flag = LivingEntity.class.getDeclaredField("isTickingEffects");
            // 入队用的队列也要在，确认是 CraftBukkit 那套「tick 期间入队、结束后重放」的机制
            LivingEntity.class.getDeclaredField("effectsToProcess");
        } catch (NoSuchFieldException e) {
            // 原版 Forge 没有入队机制，单机、客户端都是这样，不打日志
            return null;
        } catch (Throwable t) {
            LOGGER.warn("[CarianStyle] Failed to look up LivingEntity.isTickingEffects; "
                    + "effect modifiers keep the old behavior during effect ticking", t);
            return null;
        }

        if (flag.getType() != boolean.class || Modifier.isStatic(flag.getModifiers())) {
            LOGGER.warn("[CarianStyle] LivingEntity.isTickingEffects has unexpected shape ({} {}); "
                    + "effect modifiers keep the old behavior during effect ticking",
                    Modifier.toString(flag.getModifiers()), flag.getType().getName());
            return null;
        }

        // 只认 3 参重载经 addEffectCause 转调 m_147207_ 的结构，重放才必经钩子；别的混合端没核实，保持原行为
        try {
            LivingEntity.class.getDeclaredField("addEffectCause");
        } catch (NoSuchFieldException e) {
            LOGGER.info("[CarianStyle] CraftBukkit effect queue found but not the Mohist layout "
                    + "(no LivingEntity.addEffectCause); effect modifiers keep the old behavior during effect ticking");
            return null;
        } catch (Throwable t) {
            LOGGER.warn("[CarianStyle] Failed to look up LivingEntity.addEffectCause; "
                    + "effect modifiers keep the old behavior during effect ticking", t);
            return null;
        }

        try {
            flag.setAccessible(true);
            MethodHandle getter = MethodHandles.lookup().unreflectGetter(flag)
                    .asType(MethodType.methodType(boolean.class, LivingEntity.class));
            LOGGER.info("[CarianStyle] CraftBukkit effect queue detected (LivingEntity.isTickingEffects); "
                    + "effects added during effect ticking are modified once, on replay");
            return getter;
        } catch (Throwable t) {
            LOGGER.warn("[CarianStyle] Failed to access LivingEntity.isTickingEffects; "
                    + "effect modifiers keep the old behavior during effect ticking", t);
            return null;
        }
    }
}
