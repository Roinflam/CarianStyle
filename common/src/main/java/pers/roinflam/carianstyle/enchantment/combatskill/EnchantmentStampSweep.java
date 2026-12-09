package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.helper.task.SynchronizationTask;
import pers.roinflam.carianstyle.utils.util.EntityUtil;
import pers.roinflam.carianstyle.visual.effect.CarianStyleCombatArtEffects;

import java.util.List;

@AutoRegisterEnchantment(
        id = "stamp_sweep",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND}
)
public class EnchantmentStampSweep extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.stamp_sweep.desc，描述里的数是写死的

    private static final String VALUE_ID = "stamp_sweep";

    private static final EnchantmentValues.Handle MAX_TARGETS =
            EnchantmentValues.define(VALUE_ID, "max_targets",
                    20, 1, 200);

    private static final EnchantmentValues.Handle SWEEP_RADIUS =
            EnchantmentValues.define(VALUE_ID, "sweep_radius",
                    3.0D, 1.0D, 32.0D);

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "damage_per_level",
                    0.1D, 0.0D, 5.0D);


    // AOE 里的 target.hurt 会同步回到这里，原版要等 hurt 返回才取消疾跑，嵌套那层条件照样满足，
    // 不拦的话沿着怪群一层套一层（12 只僵尸一下打出 1600 多次 LivingAttackEvent）。置位期间直接放行。
    private static final ThreadLocal<Boolean> IN_SWEEP = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public EnchantmentStampSweep() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onDamageAsAttackerLowest(@NotNull EnchantmentContext ctx, int level) {
        if (IN_SWEEP.get()) {
            return;
        }

        LivingEntity attacker = ctx.getHolder();
        LivingEntity directTarget = ctx.getVictim();

        if (directTarget == null) {
            return;
        }

        if (!attacker.isSprinting()) {
            return;
        }

        // 武器不带击退附魔时，原版低蓄力命中不打断疾跑，疾跑中连点每下都放一圈 AOE，所以要满蓄力
        if (!isFullyCharged(attacker)) {
            return;
        }

        int effectiveLevel = level;
        effectiveLevel = capLevel(effectiveLevel, LEVEL_CAP.getInt());

        if (attacker instanceof ServerPlayer) {
            performSpinAnimation((ServerPlayer) attacker);
        }

        // 半径和下面的 AOE 判定共用 SWEEP_RADIUS，刀光扫到哪就打到哪
        if (attacker.level() instanceof ServerLevel serverLevel) {
            CarianStyleCombatArtEffects.spinSlash(
                    serverLevel,
                    attacker.getX(), attacker.getY(), attacker.getZ(),
                    attacker.getYRot(), (float) SWEEP_RADIUS.get()
            );
        }

        float baseDamage = ctx.getDamage();
        float bonusDamage = baseDamage * effectiveLevel * (float) DAMAGE_PER_LEVEL.get();

        ctx.addDamage(bonusDamage);

        List<LivingEntity> nearbyEntities = EntityUtil.getNearbyEntities(
                LivingEntity.class,
                attacker,
                SWEEP_RADIUS.get(),
                entity -> {
                    if (entity.equals(attacker)) {
                        return false;
                    }
                    // 排除直接目标（已通过ctx增伤）
                    if (entity.equals(directTarget)) {
                        return false;
                    }
                    if (entity.isAlliedTo(attacker)) {
                        return false;
                    }
                    return true;
                }
        );

        // AOE 用 mobAttack(attacker)，每个目标自己的受击类附魔都会触发，命中数要封顶
        int hitCount = 0;
        IN_SWEEP.set(Boolean.TRUE);
        try {
            for (LivingEntity target : nearbyEntities) {
                if (hitCount >= MAX_TARGETS.getInt()) {
                    break;
                }
                DamageSource damageSource = attacker.damageSources().mobAttack(attacker);
                target.hurt(damageSource, baseDamage + bonusDamage);
                hitCount++;
            }
        } finally {
            IN_SWEEP.set(Boolean.FALSE);
        }
    }

    private void performSpinAnimation(@NotNull ServerPlayer player) {
        final double initialX = player.getX();
        final double initialY = player.getY();
        final double initialZ = player.getZ();
        final float initialYaw = player.getYRot();
        final float initialPitch = player.getXRot();

        final int duration = 12;
        final float degreePerTick = 360.0f / duration;

        new SynchronizationTask(0, 1) {
            private int tick = 0;

            @Override
            public void run() {
                if (++tick > duration || !player.isAlive()) {
                    player.connection.teleport(initialX, initialY, initialZ, initialYaw, initialPitch);
                    this.cancel();
                    return;
                }

                float currentYaw = initialYaw + (degreePerTick * tick);
                while (currentYaw >= 360.0f) currentYaw -= 360.0f;
                while (currentYaw < 0.0f) currentYaw += 360.0f;

                player.connection.teleport(initialX, initialY, initialZ, currentYaw, initialPitch);
            }
        }.start();
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((10 + (enchantmentLevel - 1) * 15) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
