package pers.roinflam.carianstyle.utils.util;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.enchantment.recollect.EnchantmentTimeReversal;
import pers.roinflam.carianstyle.mixin.accessor.LivingEntityAccessor;
import pers.roinflam.carianstyle.mixin.accessor.SynchedEntityDataAccessor;
import pers.roinflam.carianstyle.source.NewDamageSource;
import pers.roinflam.carianstyle.utils.ReflectionCache;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class EntityLivingUtil {

    // 和出血、切腹的致死一击取同一个值：压得过吸收和百分比减伤，后续乘算又不会溢出
    private static final float LETHAL_DAMAGE_MULTIPLIER = 10.0f;

    // 只吸收浮点误差；探测量要明显大于它，不然没变化也会被判成对上了
    private static final float HEALTH_PROBE_TOLERANCE = 0.01f;

    private static final Map<Class<?>, HealthFieldInfo> HEALTH_FIELD_CACHE = new ConcurrentHashMap<>();

    private enum DamageMethod {
        SET_HEALTH,
        // 预留，发现流程目前不会给出这一种
        VANILLA_FIELD,
        CUSTOM_FIELD
    }

    private static class HealthFieldInfo {
        final DamageMethod method;
        final EntityDataAccessor<?> accessor;
        final boolean isFloat;

        HealthFieldInfo() {
            this.method = DamageMethod.SET_HEALTH;
            this.accessor = null;
            this.isFloat = false;
        }

        HealthFieldInfo(DamageMethod method, EntityDataAccessor<?> accessor, boolean isFloat) {
            this.method = method;
            this.accessor = accessor;
            this.isFloat = isFloat;
        }
    }

    public static void setJumped(@Nonnull LivingEntity livingEntity) {
        ReflectionCache.setJumpTicks(livingEntity, 10);
    }

    public static void accelerateItemUse(@Nonnull LivingEntity livingEntity, int ticks) {
        ReflectionCache.reduceUseItemRemaining(livingEntity, ticks);
    }

    public static void updateHeld(@Nonnull LivingEntity livingEntity) {
        ReflectionCache.invokeUpdatingUsingItem(livingEntity);
    }

    // 原版要等 hurt 收尾才记「被哪个玩家打过」。在一击的伤害事件里追加伤害或直接致死，怪会死在这之前，
    // 掉落物照出、经验不掉，所以动手前先记上。100 是原版 hurt 给的时长。
    // 受害者是玩家时不记：玩家死了本来就掉经验，记了反而让插件把这次死亡算成玩家击杀。
    public static void creditKill(@Nonnull LivingEntity victim, @Nullable Entity attacker) {
        if (!(attacker instanceof Player player) || victim instanceof Player) {
            return;
        }
        LivingEntityAccessor accessor = (LivingEntityAccessor) victim;
        accessor.carianstyle$setLastHurtByPlayer(player);
        accessor.carianstyle$setLastHurtByPlayerTime(100);
    }

    // 血量真的归零才 die()：模组怪可能覆写 setHealth 或把血量存在别处，扣血没生效就 die() 会留下 dead=true 但血量大于 0、打不死也清不掉的实体。
    // 这时走一次原版 /kill 的伤害兜底，还活着就算了，不强行标记死亡。
    public static void kill(@Nullable LivingEntity livingEntity, @Nonnull DamageSource damageSource) {
        if (livingEntity != null && livingEntity.isAlive()) {
            creditKill(livingEntity, damageSource.getEntity());
            damageHealthDirectly(livingEntity, livingEntity.getHealth());
            if (livingEntity.getHealth() <= 0.0F) {
                livingEntity.die(damageSource);
            } else {
                livingEntity.hurt(livingEntity.damageSources().genericKill(), Float.MAX_VALUE);
            }
        }
    }

    // 不够付时不能把血量写成 0 就算完，那样不触发死亡、停在 0 血；和出血的致死路径一样走 hurt()，图腾和免死类附魔拦得住。
    // 回溯期间不扣：回溯无敌，而且这一击的 10 倍最大生命会被算进储存伤害。
    public static void payHealthCost(@Nonnull LivingEntity entity, float cost) {
        if (EnchantmentTimeReversal.isReversing(entity)) {
            return;
        }
        float remaining = entity.getHealth() - cost;
        if (remaining > 0.0F) {
            entity.setHealth(remaining);
        } else {
            entity.hurt(NewDamageSource.hemorrhage(entity.level()), entity.getMaxHealth() * LETHAL_DAMAGE_MULTIPLIER);
        }
    }

    // 模组怪不一定让 setHealth 生效，每个实体类第一次扣时探一遍真正的扣血方式，之后走缓存
    @SuppressWarnings("unchecked")
    public static void damageHealthDirectly(LivingEntity entity, float damage) {
        if (entity.isDeadOrDying()) {
            return;
        }

        float currentHealth = entity.getHealth();
        float targetHealth = Math.max(0.0F, currentHealth - damage);

        if (!ConfigLoader.enableTrueDamage) {
            entity.setHealth(targetHealth);
            return;
        }

        HealthFieldInfo cachedInfo = HEALTH_FIELD_CACHE.get(entity.getClass());

        if (cachedInfo != null) {
            applyDamageWithCachedInfo(entity, targetHealth, cachedInfo);
            return;
        }

        // 探测完血量已经恢复，下面再按真实目标血量扣
        HealthFieldInfo discoveredInfo = discoverHealthHandlingMethod(entity, currentHealth);
        HEALTH_FIELD_CACHE.put(entity.getClass(), discoveredInfo);
        applyDamageWithCachedInfo(entity, targetHealth, discoveredInfo);
    }

    // 只有这一次把活实体扣到 0 才 die()：die() 开头就发 LivingDeathEvent，对已经死了的再调一次，事件会重发
    public static void damageHealthDirectly(@Nonnull LivingEntity entity, float damage, @Nonnull DamageSource source) {
        boolean wasAlive = entity.isAlive();
        damageHealthDirectly(entity, damage);

        if (wasAlive && entity.getHealth() <= 0.0F) {
            creditKill(entity, source.getEntity());
            entity.die(source);
        }
    }

    // 是的话连续几次扣血可以先按 clamp(max(0, 血量 - 伤害), 0, 最大生命) 算好、最后只 setHealth 一次，结果逐位相同。
    // 这个类还没探过（没缓存）时返回 false，调用方照旧逐次扣。
    public static boolean isPlainSetHealth(@Nonnull LivingEntity entity) {
        if (!ConfigLoader.enableTrueDamage) {
            return true;
        }
        HealthFieldInfo info = HEALTH_FIELD_CACHE.get(entity.getClass());
        return info != null && info.method == DamageMethod.SET_HEALTH;
    }

    @SuppressWarnings("unchecked")
    private static void applyDamageWithCachedInfo(LivingEntity entity, float targetHealth, HealthFieldInfo info) {
        try {
            switch (info.method) {
                case SET_HEALTH:
                    entity.setHealth(targetHealth);
                    break;

                case VANILLA_FIELD:
                case CUSTOM_FIELD:
                    SynchedEntityData entityData = entity.getEntityData();
                    EntityDataAccessor accessor = info.accessor;

                    if (info.isFloat) {
                        entityData.set(accessor, targetHealth);
                    } else {
                        entityData.set(accessor, (double) targetHealth);
                    }
                    break;
            }
        } catch (Exception e) {
            LogUtil.error("应用伤害失败: " + entity.getName().getString() + " (方式: " + info.method + ")", e);
            entity.setHealth(targetHealth);
        }
    }

    // 探测用当前血量的一半、试完恢复，不用本次真实伤害：每 tick 的伤害可能小于容差，setHealth 是空操作的实体也会被判成有效。
    // 命定之死先降最大生命时血量会高于上限，setHealth 被压到上限，比较要按压过之后的值算，不然生效了也被判成无效。
    private static HealthFieldInfo discoverHealthHandlingMethod(LivingEntity entity, float currentHealth) {

        String entityName = entity.getClass().getSimpleName();

        LogUtil.debug("[真伤系统] 步骤1：测试 " + entityName + " 的 setHealth 方法");

        try {
            float probeHealth = currentHealth * 0.5f;
            float expectedHealth = Mth.clamp(probeHealth, 0.0F, entity.getMaxHealth());
            float tolerance = probeTolerance(currentHealth);

            entity.setHealth(probeHealth);
            float actualHealth = entity.getHealth();
            entity.setHealth(currentHealth);

            if (Math.abs(actualHealth - expectedHealth) < tolerance
                    && Math.abs(actualHealth - currentHealth) >= tolerance) {
                LogUtil.info("[真伤系统] " + entityName + " 使用 SET_HEALTH 方式");
                return new HealthFieldInfo();
            }

            LogUtil.debug("[真伤系统] " + entityName + " 的 setHealth 无效，进入步骤2");
        } catch (Exception e) {
            LogUtil.error("[真伤系统] " + entityName + " 测试 setHealth 时出错", e);
        }

        LogUtil.debug("[真伤系统] 步骤2：暴力查找 " + entityName + " 的真实血量字段");

        HealthFieldInfo customFieldInfo = bruteForceFindHealthField(entity, currentHealth);

        if (customFieldInfo != null && customFieldInfo.method == DamageMethod.CUSTOM_FIELD) {
            LogUtil.info("[真伤系统] " + entityName + " 使用 CUSTOM_FIELD 方式");
            return customFieldInfo;
        }

        LogUtil.warn("[真伤系统] " + entityName + " 所有方法都失败，降级为 SET_HEALTH");
        return new HealthFieldInfo();
    }

    // 血量极低时跟着缩小，保证始终明显小于探测量（当前血量的一半）
    private static float probeTolerance(float currentHealth) {
        return Math.min(HEALTH_PROBE_TOLERANCE, currentHealth * 0.1f);
    }

    // 数值恰好等于血量的同步字段不止一个（护盾、阶段阈值之类），试探量要明显大于容差：写入后 getHealth() 跟着变、恢复后变回去，两头都对才算。
    // 判错了结果会按实体类缓存，这类怪的真伤之后全写到错误字段上，再也打不死。
    private static HealthFieldInfo bruteForceFindHealthField(LivingEntity entity, float currentHealth) {
        try {
            SynchedEntityData entityData = entity.getEntityData();

            Map<Integer, SynchedEntityData.DataItem<?>> itemsById =
                    ((SynchedEntityDataAccessor) entityData).carianstyle$getItemsById();

            float tolerance = probeTolerance(currentHealth);

            for (SynchedEntityData.DataItem<?> item : itemsById.values()) {
                Object value = item.getValue();

                if (!(value instanceof Float || value instanceof Double)) {
                    continue;
                }

                float fieldValue = value instanceof Float ? (Float) value : ((Double) value).floatValue();

                if (Math.abs(fieldValue - currentHealth) < tolerance) {
                    float testValue = currentHealth * 0.5f;
                    Object originalValue = value;
                    boolean isFloat = value instanceof Float;

                    try {
                        SynchedEntityData.DataItem dataItem = item;
                        if (isFloat) {
                            dataItem.setValue(testValue);
                        } else {
                            dataItem.setValue((double) testValue);
                        }

                        boolean followed = Math.abs(entity.getHealth() - testValue) < tolerance;

                        dataItem.setValue(originalValue);

                        boolean restored = Math.abs(entity.getHealth() - currentHealth) < tolerance;

                        if (followed && restored) {
                            return new HealthFieldInfo(DamageMethod.CUSTOM_FIELD, item.getAccessor(), isFloat);
                        }
                    } catch (Exception e) {
                        try {
                            ((SynchedEntityData.DataItem) item).setValue(originalValue);
                        } catch (Exception ignored) {
                        }
                    }
                }
            }

        } catch (Exception e) {
            LogUtil.error("暴力查找血量字段失败: " + entity.getName().getString(), e);
        }

        return null;
    }

    public static void clearHealthCache() {
        HEALTH_FIELD_CACHE.clear();
        LogUtil.info("[真伤系统] 已清空血量处理缓存");
    }

    public static String getCacheStats() {
        int setHealthCount = 0;
        int vanillaFieldCount = 0;
        int customFieldCount = 0;

        for (HealthFieldInfo info : HEALTH_FIELD_CACHE.values()) {
            switch (info.method) {
                case SET_HEALTH -> setHealthCount++;
                case VANILLA_FIELD -> vanillaFieldCount++;
                case CUSTOM_FIELD -> customFieldCount++;
            }
        }

        return String.format(
                "[真伤系统缓存] 总计: %d | SET_HEALTH: %d | VANILLA_FIELD: %d | CUSTOM_FIELD: %d",
                HEALTH_FIELD_CACHE.size(), setHealthCount, vanillaFieldCount, customFieldCount
        );
    }
}