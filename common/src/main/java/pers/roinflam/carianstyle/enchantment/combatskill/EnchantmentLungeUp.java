package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
import pers.roinflam.carianstyle.visual.effect.CarianStyleCombatArtEffects;

@AutoRegisterEnchantment(
        id = "lunge_up",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND}
)
public class EnchantmentLungeUp extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.lunge_up.desc，描述里的数是写死的

    private static final String VALUE_ID = "lunge_up";

    private static final EnchantmentValues.Handle KNOCKUP_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "knockup_per_level",
                    0.3D, 0.0D, 3.0D);

    private static final EnchantmentValues.Handle DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "damage_per_level",
                    0.15D, 0.0D, 5.0D);

    public EnchantmentLungeUp() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onHurtAsAttacker(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();
        LivingEntity victim = ctx.getVictim();

        if (victim == null) {
            return;
        }

        if (!attacker.isSprinting()) {
            return;
        }

        // 武器不带击退附魔时，原版低蓄力命中不打断疾跑，疾跑中连点能把一群怪挨个挑飞，所以要满蓄力
        if (!isFullyCharged(attacker)) {
            return;
        }

        attacker.setSprinting(false);

        // 急停这一刻就播，不等 5 tick 后的击飞：冲刺被打断、被上缓慢的那一下没有提示，会以为卡了一下
        if (attacker.level() instanceof ServerLevel serverLevel) {
            CarianStyleCombatArtEffects.lungeUp(serverLevel, attacker, victim);
        }

        attacker.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 10, 6));

        new SynchronizationTask(5) {
            @Override
            public void run() {
                if (!attacker.isAlive() || !victim.isAlive()) {
                    return;
                }

                victim.setDeltaMovement(
                        victim.getDeltaMovement().x,
                        level * KNOCKUP_PER_LEVEL.get(),
                        victim.getDeltaMovement().z
                );
                victim.hurtMarked = true;
            }
        }.start();

        ctx.addDamage(ctx.getDamage() * level * (float) DAMAGE_PER_LEVEL.get());
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((15 + (enchantmentLevel - 1) * 5) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
