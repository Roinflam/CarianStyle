package pers.roinflam.carianstyle.potion;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.event.damage.LivingHurtEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.base.potion.icon.IconBase;
import pers.roinflam.carianstyle.config.ConfigLoader;

import javax.annotation.Nonnull;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@EventBusSubscriber
public class MobEffectGoldenVow extends IconBase {

    public MobEffectGoldenVow(boolean isBadEffectIn, int liquidColorIn) {
        super(isBadEffectIn ? MobEffectCategory.HARMFUL : MobEffectCategory.BENEFICIAL, liquidColorIn);
    }

    @SubscribeEvent
    public static void onLivingHurt(@Nonnull LivingHurtEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        DamageSource damageSource = evt.getSource();
        if (damageSource.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }

        LivingEntity victim = evt.getEntity();

        if (victim.hasEffect(pers.roinflam.carianstyle.init.CarianStylePotion.GOLDEN_VOW.get())) {
            int amplifier = victim.getEffect(pers.roinflam.carianstyle.init.CarianStylePotion.GOLDEN_VOW.get()).getAmplifier();
            int level = ConfigLoader.capEffectLevel(amplifier + 1, ConfigLoader.goldenVowVictimMaxLevel);
            // 倍率不能小于 0：效果等级还可能被野兽健壮这类附魔抬高，负的伤害量会被后面的增减伤带歪
            evt.setAmount(evt.getAmount() * Math.max(0.0f, 1 - level * 0.1f));
        }

        if (damageSource.getEntity() instanceof LivingEntity) {
            LivingEntity attacker = (LivingEntity) damageSource.getEntity();
            if (attacker.hasEffect(pers.roinflam.carianstyle.init.CarianStylePotion.GOLDEN_VOW.get())) {
                int amplifier = attacker.getEffect(pers.roinflam.carianstyle.init.CarianStylePotion.GOLDEN_VOW.get()).getAmplifier();
                int level = ConfigLoader.capEffectLevel(amplifier + 1, ConfigLoader.goldenVowAttackerMaxLevel);
                evt.setAmount(evt.getAmount() * (1 + level * 0.15f));
            }
        }
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return true;
    }
}