package pers.roinflam.carianstyle.enchantment.dead;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import pers.roinflam.carianstyle.event.PlayerEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.dynamicattr.ClientSyncEffectHelper;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeManager;
import pers.roinflam.carianstyle.dynamicattr.dynamiceffect.DynamicAttributes;
import pers.roinflam.carianstyle.source.NewDamageSource;
import pers.roinflam.carianstyle.enchantment.recollect.EnchantmentTimeReversal;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.helper.task.SynchronizationTask;
import pers.roinflam.carianstyle.utils.util.EntityLivingUtil;
import pers.roinflam.carianstyle.utils.util.EntityUtil;
import pers.roinflam.carianstyle.visual.effect.CarianStyleEffects;

import java.util.ArrayList;
import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.LivingTickEvent;

@AutoRegisterEnchantment(
        id = "epilepsy_spread",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.DEAD,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.ARMOR,
        slots = {EnchantSlot.HEAD, EnchantSlot.CHEST, EnchantSlot.LEGS, EnchantSlot.FEET}
)
public class EnchantmentEpilepsySpread extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.epilepsy_spread.desc，描述里的数是写死的

    private static final String VALUE_ID = "epilepsy_spread";

    private static final EnchantmentValues.Handle MAX_SEARCH_RADIUS =
            EnchantmentValues.define(VALUE_ID, "max_search_radius",
                    16, 1, 64);

    private static final EnchantmentValues.Handle MAX_TARGETS =
            EnchantmentValues.define(VALUE_ID, "max_targets",
                    24, 1, 200);

    private static final EnchantmentValues.Handle PENDING_DEATH_EXPIRY =
            EnchantmentValues.define(VALUE_ID, "pending_death_expiry",
                    72000, 20, 432000);

    private static final EnchantmentValues.Handle PENDING_DEATH_DELAY =
            EnchantmentValues.define(VALUE_ID, "pending_death_delay",
                    20, 1, 1200);

    private static final EnchantmentValues.Handle TRIGGER_HEALTH_RATIO =
            EnchantmentValues.define(VALUE_ID, "trigger_health_ratio",
                    0.3D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle REVIVE_HEALTH_RATIO =
            EnchantmentValues.define(VALUE_ID, "revive_health_ratio",
                    0.3D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle COOLDOWN =
            EnchantmentValues.define(VALUE_ID, "cooldown",
                    1800, 20, 144000);

    private static final EnchantmentValues.Handle RADIUS_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "radius_per_level",
                    4, 1, 32);

    private static final EnchantmentValues.Handle KNOCKBACK_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "knockback_per_level",
                    0.7D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle SELF_DOT_RATIO =
            EnchantmentValues.define(VALUE_ID, "self_dot_ratio",
                    0.3D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle TARGET_DOT_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "target_dot_per_level",
                    0.3D, 0.0D, 2.0D);


    private static final String PENDING_DEATH_KEY = "epilepsy_spread_pending_death";

    public EnchantmentEpilepsySpread() {
        super(EnchantmentCategory.ARMOR, new EquipmentSlot[]{
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET
        });
    }

    @Override
    protected void onDamageAsVictimLowest(@NotNull EnchantmentContext ctx, int pieceLevel) {
        if (ctx.canHarmInCreative()) {
            return;
        }

        LivingEntity hurter = ctx.getHolder();
        int level = highestLevel(hurter);

        if (EnchantmentDataManager.isOnCooldown("epilepsy_spread_cooldown", hurter.getUUID())) {
            return;
        }

        if (hurter.getHealth() - ctx.getDamage() <= hurter.getMaxHealth() * TRIGGER_HEALTH_RATIO.get()) {
            EnchantmentDataManager.setData("epilepsy_spread_active", hurter.getUUID(), true);
            EnchantmentDataManager.setCooldown("epilepsy_spread_cooldown", hurter.getUUID(), COOLDOWN.getInt());

            ctx.cancelEvent();
            hurter.setHealth(hurter.getMaxHealth() * (float) REVIVE_HEALTH_RATIO.get());
            hurter.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 6));

            // 必须在这里播，不能挪进下面延迟 30 tick 的任务：客户端演出的爆发点（p≈0.42）正好对上灼烧阶段
            if (hurter.level() instanceof ServerLevel serverLevel) {
                CarianStyleEffects.frenziedFlame(serverLevel, hurter);
            }

            int searchRadius = Math.min(level * RADIUS_PER_LEVEL.getInt(), MAX_SEARCH_RADIUS.getInt());

            List<LivingEntity> rawEntities = EntityUtil.getNearbyEntities(
                    LivingEntity.class,
                    hurter,
                    searchRadius
            );

            // 每个目标一个 SynchronizationTask，目标数不封顶会把任务表撑爆
            List<LivingEntity> entities = new ArrayList<>();
            int hitCount = 0;
            for (LivingEntity entityLivingBase : rawEntities) {
                if (hitCount >= MAX_TARGETS.getInt()) {
                    break;
                }
                entities.add(entityLivingBase);

                entityLivingBase.playSound(SoundEvents.GHAST_HURT, 1, 1);
                if (!entityLivingBase.equals(hurter)) {
                    // 方向须为 hurter - entity（从 entity 指向 hurter），
                    // knockback 内部取反后才能把 entity 推离 hurter
                    double x = hurter.getX() - entityLivingBase.getX();
                    double z = hurter.getZ() - entityLivingBase.getZ();
                    float stronge = (float) (level * KNOCKBACK_PER_LEVEL.get()
                            * Math.max(Math.abs(x), Math.abs(z)) / 14);
                    entityLivingBase.knockback(stronge, x, z);
                }
                hitCount++;
            }

            int finalLevel = level;
            new SynchronizationTask(30) {
                @Override
                public void run() {
                    if (!entities.isEmpty()) {
                        for (Entity entity : entities) {
                            LivingEntity entityLivingBase = (LivingEntity) entity;
                            entityLivingBase.playSound(SoundEvents.GHAST_HURT, 1, 1);

                            DynamicAttributeManager.apply(entityLivingBase,
                                    DynamicAttributes.EPILEPSY_FIRE_BURNING.createInstance(3 * 20 + 5, 0));
                            ClientSyncEffectHelper.onAttributeApplied(
                                    entityLivingBase, DynamicAttributes.EPILEPSY_FIRE_BURNING);

                            new SynchronizationTask(5, 1) {
                                private int tick = 0;

                                @Override
                                public void run() {
                                    if (++tick > 60 || !entityLivingBase.isAlive()) {
                                        this.cancel();
                                        return;
                                    }

                                    if (entityLivingBase.equals(hurter)) {
                                        float damage = hurter.getMaxHealth() * (float) SELF_DOT_RATIO.get() / 60;
                                        if (hurter.getHealth() - damage * 2 > 0) {
                                            EntityLivingUtil.damageHealthDirectly(hurter, damage);
                                        } else {
                                            EnchantmentDataManager.removeData(
                                                    "epilepsy_spread_active", hurter.getUUID());
                                            EntityLivingUtil.kill(hurter,
                                                    NewDamageSource.epilepsyFire(hurter.level()));
                                            this.cancel();
                                        }
                                    } else if (!EnchantmentTimeReversal.isReversing(entityLivingBase)) {
                                        float damage = hurter.getMaxHealth() * finalLevel * (float) TARGET_DOT_PER_LEVEL.get() * 2 / 60;
                                        if (entityLivingBase.getHealth() - damage * 2 > 0) {
                                            EntityLivingUtil.damageHealthDirectly(entityLivingBase, damage);
                                        } else {
                                            EntityLivingUtil.kill(entityLivingBase,
                                                    NewDamageSource.epilepsyFire(entityLivingBase.level()));
                                            this.cancel();
                                        }
                                    }
                                }
                            }.start();
                        }
                    }

                    new SynchronizationTask(66) {
                        @Override
                        public void run() {
                            // 持有者已离线时 kill 会因 isAlive() 为 false 空转，这次死亡就逃掉了；记下标记，重登时补上。
                            // 标记只在内存里，服务器重启就丢，要真持久化得走 NBT / Capability，不值得。
                            if (hurter.isAlive()) {
                                EntityLivingUtil.kill(hurter, NewDamageSource.epilepsyFire(hurter.level()));
                            } else if (hurter instanceof Player) {
                                EnchantmentDataManager.setData(
                                        PENDING_DEATH_KEY, hurter.getUUID(), true, PENDING_DEATH_EXPIRY.getInt());
                            }
                            EnchantmentDataManager.removeData("epilepsy_spread_active", hurter.getUUID());
                        }
                    }.start();
                }
            }.start();
        }
    }

    @Override
    protected void onDefendHighest(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity hurter = ctx.getHolder();
        Boolean isActive = EnchantmentDataManager.getData("epilepsy_spread_active", hurter.getUUID());

        if (isActive != null && isActive) {
            ctx.cancelEvent();
        }
    }

    // 拉取无敌期间在客户端压制跳跃，不然本地预测会抖
    @EventBusSubscriber
    public static class ClientEventHandler {

        @SubscribeEvent
        public static void onLivingUpdate(@NotNull LivingTickEvent evt) {
            if (evt.getEntity().level().isClientSide) {
                LivingEntity entityLiving = evt.getEntity();
                Boolean isActive = EnchantmentDataManager.getData(
                        "epilepsy_spread_active", entityLiving.getUUID());

                if (isActive != null && isActive) {
                    EntityLivingUtil.setJumped(entityLiving);
                }
            }
        }
    }

    @EventBusSubscriber
    public static class ServerEventHandler {

        @SubscribeEvent
        public static void onPlayerLoggedIn(@NotNull PlayerEvent.PlayerLoggedInEvent evt) {
            Player player = evt.getEntity();
            if (player.level().isClientSide) {
                return;
            }

            Boolean pending = EnchantmentDataManager.getData(PENDING_DEATH_KEY, player.getUUID());
            if (pending == null || !pending) {
                return;
            }

            // 先清标记再补刀：即使补刀因任何原因失败也不会陷入「每次登录都被杀」的死循环
            EnchantmentDataManager.removeData(PENDING_DEATH_KEY, player.getUUID());

            new SynchronizationTask(PENDING_DEATH_DELAY.getInt()) {
                @Override
                public void run() {
                    if (player.isAlive()) {
                        EntityLivingUtil.kill(player, NewDamageSource.epilepsyFire(player.level()));
                    }
                }
            }.start();
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((36 + (enchantmentLevel - 1) * 20) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
