package pers.roinflam.carianstyle.enchantment.dead;

import net.minecraft.server.level.ServerLevel;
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
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.source.NewDamageSource;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.helper.dot.DamageOverTimeManager;
import pers.roinflam.carianstyle.utils.helper.task.SynchronizationTask;
import pers.roinflam.carianstyle.utils.util.EntityLivingUtil;
import pers.roinflam.carianstyle.utils.util.EntityUtil;
import pers.roinflam.carianstyle.visual.effect.CarianStyleEffects;

import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.LivingTickEvent;

// 两阶段 AOE，第二阶段每个目标都要走 damageHealthDirectly、addEffect、knockback 三条事件链，
// 高等级下一次触发就能让 tick 超过看门狗阈值，半径和目标数的上限别放宽。
@AutoRegisterEnchantment(
        id = "scarlet_lonia",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.DEAD,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.ARMOR,
        slots = {EnchantSlot.HEAD, EnchantSlot.CHEST, EnchantSlot.LEGS, EnchantSlot.FEET}
)
public class EnchantmentScarletLonia extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.scarlet_lonia.desc，描述里的数是写死的

    private static final String VALUE_ID = "scarlet_lonia";

    private static final EnchantmentValues.Handle MAX_KNOCKBACK_RADIUS =
            EnchantmentValues.define(VALUE_ID, "max_knockback_radius",
                    16, 1, 64);

    private static final EnchantmentValues.Handle MAX_DAMAGE_RADIUS =
            EnchantmentValues.define(VALUE_ID, "max_damage_radius",
                    12, 1, 64);

    private static final EnchantmentValues.Handle MAX_TARGETS =
            EnchantmentValues.define(VALUE_ID, "max_targets",
                    24, 1, 200);

    private static final EnchantmentValues.Handle PENDING_DEATH_EXPIRY =
            EnchantmentValues.define(VALUE_ID, "pending_death_expiry",
                    72000, 20, 432000);

    private static final EnchantmentValues.Handle PENDING_DEATH_DELAY =
            EnchantmentValues.define(VALUE_ID, "pending_death_delay",
                    20, 1, 1200);

    private static final EnchantmentValues.Handle COOLDOWN =
            EnchantmentValues.define(VALUE_ID, "cooldown",
                    1800, 20, 144000);

    private static final EnchantmentValues.Handle KNOCKBACK_RADIUS_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "knockback_radius_per_level",
                    4, 1, 32);

    private static final EnchantmentValues.Handle DAMAGE_RADIUS_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "damage_radius_per_level",
                    2, 1, 32);

    private static final EnchantmentValues.Handle KNOCKBACK_STRENGTH_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "knockback_strength_per_level",
                    0.7D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "damage_per_level",
                    0.05D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle ROT_SECONDS_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "rot_seconds_per_level",
                    10, 1, 120);

    private static final EnchantmentValues.Handle FINAL_KNOCKBACK_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "final_knockback_per_level",
                    0.75D, 0.0D, 5.0D);


    private static final String PENDING_DEATH_KEY = "scarlet_lonia_pending_death";

    public EnchantmentScarletLonia() {
        super(EnchantmentCategory.ARMOR, new EquipmentSlot[]{
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET
        });
    }

    @Override
    protected void onDeath(@NotNull EnchantmentContext ctx, int pieceLevel) {
        // 夏玻利利、癫火反噬致死的那一击也带无视无敌，这种照样触发本附魔
        if (ctx.canHarmInCreative() && !DamageOverTimeManager.isSelfLethalBlow(ctx.getDamageSource())) {
            return;
        }

        LivingEntity hurter = ctx.getHolder();
        int level = highestLevel(hurter);

        if (EnchantmentDataManager.isOnCooldown("scarlet_lonia_cooldown", hurter.getUUID())) {
            Boolean isActive = EnchantmentDataManager.getData("scarlet_lonia_active", hurter.getUUID());
            if (isActive != null && isActive) {
                ctx.cancelEvent();
                hurter.setHealth(1);
            }
            return;
        }

        EnchantmentDataManager.setData("scarlet_lonia_active", hurter.getUUID(), true);
        EnchantmentDataManager.setCooldown("scarlet_lonia_cooldown", hurter.getUUID(), COOLDOWN.getInt());

        ctx.cancelEvent();
        hurter.setHealth(1);
        hurter.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 6));

        // 必须在这里播，不能挪进下面延迟 30 tick 的任务：客户端演出的盛放点（p≈0.42）正好对上第二阶段爆发
        if (hurter.level() instanceof ServerLevel serverLevel) {
            CarianStyleEffects.scarletBloom(serverLevel, hurter);
        }

        int knockbackRadius = Math.min(level * KNOCKBACK_RADIUS_PER_LEVEL.getInt(), MAX_KNOCKBACK_RADIUS.getInt());

        List<LivingEntity> entities = EntityUtil.getNearbyEntities(
                LivingEntity.class,
                hurter,
                knockbackRadius,
                entityLivingBase -> !entityLivingBase.equals(hurter)
        );

        int knockbackHitCount = 0;
        for (LivingEntity entityLivingBase : entities) {
            if (knockbackHitCount >= MAX_TARGETS.getInt()) {
                break;
            }
            // 方向须为 hurter - entity（从 entity 指向 hurter），
            // knockback 内部取反后才能把 entity 推离 hurter
            double x = hurter.getX() - entityLivingBase.getX();
            double z = hurter.getZ() - entityLivingBase.getZ();
            float stronge = (float) (level * KNOCKBACK_STRENGTH_PER_LEVEL.get()
                            * Math.max(Math.abs(x), Math.abs(z)) / 14);
            entityLivingBase.knockback(stronge, x, z);
            knockbackHitCount++;
        }

        int finalLevel = level;
        new SynchronizationTask(30) {
            @Override
            public void run() {
                int damageRadius = Math.min(finalLevel * DAMAGE_RADIUS_PER_LEVEL.getInt(), MAX_DAMAGE_RADIUS.getInt());

                List<LivingEntity> nearbyEntities = EntityUtil.getNearbyEntities(
                        LivingEntity.class,
                        hurter,
                        damageRadius,
                        entityLivingBase -> !entityLivingBase.equals(hurter)
                );

                if (!nearbyEntities.isEmpty()) {
                    int damageHitCount = 0;
                    for (Entity entity : nearbyEntities) {
                        if (damageHitCount >= MAX_TARGETS.getInt()) {
                            break;
                        }
                        LivingEntity entityLivingBase = (LivingEntity) entity;
                        float damage = entityLivingBase.getHealth() * finalLevel * (float) DAMAGE_PER_LEVEL.get();
                        EntityLivingUtil.damageHealthDirectly(entityLivingBase, damage);

                        entityLivingBase.addEffect(new MobEffectInstance(
                                CarianStylePotion.SCARLET_ROT.get(),
                                    finalLevel * ROT_SECONDS_PER_LEVEL.getInt() * 20, finalLevel - 1));

                        double x = hurter.getX() - entityLivingBase.getX();
                        double z = hurter.getZ() - entityLivingBase.getZ();
                        entityLivingBase.knockback(finalLevel * (float) FINAL_KNOCKBACK_PER_LEVEL.get(), x, z);
                        damageHitCount++;
                    }
                }

                EnchantmentDataManager.removeData("scarlet_lonia_active", hurter.getUUID());

                // 持有者已离线时 kill 会因 isAlive() 为 false 空转，这次死亡就逃掉了；记下标记，重登时补上。
                // 标记只在内存里，服务器重启就丢，要真持久化得走 NBT / Capability，不值得。
                if (hurter.isAlive()) {
                    EntityLivingUtil.kill(hurter, NewDamageSource.scarletRot(hurter.level()));
                } else if (hurter instanceof Player) {
                    EnchantmentDataManager.setData(
                            PENDING_DEATH_KEY, hurter.getUUID(), true, PENDING_DEATH_EXPIRY.getInt());
                }
            }
        }.start();
    }

    @Override
    protected void onDefendHighest(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity hurter = ctx.getHolder();
        Boolean isActive = EnchantmentDataManager.getData("scarlet_lonia_active", hurter.getUUID());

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
                Boolean isActive = EnchantmentDataManager.getData("scarlet_lonia_active", entityLiving.getUUID());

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
                        EntityLivingUtil.kill(player, NewDamageSource.scarletRot(player.level()));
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
