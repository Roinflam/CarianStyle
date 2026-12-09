package pers.roinflam.carianstyle.potion;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.event.damage.LivingDamageEvent;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.base.potion.icon.IconBase;
import pers.roinflam.carianstyle.config.ConfigLoader;

import javax.annotation.Nonnull;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@EventBusSubscriber
public class MobEffectProtectionOfTheErdtree extends IconBase {

    public MobEffectProtectionOfTheErdtree(boolean isBadEffectIn, int liquidColorIn) {
        super(isBadEffectIn ? MobEffectCategory.HARMFUL : MobEffectCategory.BENEFICIAL, liquidColorIn);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingDamage(@Nonnull LivingDamageEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        DamageSource damageSource = evt.getSource();

        if (damageSource.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }

        if (damageSource.getEntity() instanceof LivingEntity) {
            return;
        }

        LivingEntity victim = evt.getEntity();
        if (victim.hasEffect(pers.roinflam.carianstyle.init.CarianStylePotion.PROTECTION_OF_THE_ERDTREE.get())) {
            int amplifier = victim.getEffect(pers.roinflam.carianstyle.init.CarianStylePotion.PROTECTION_OF_THE_ERDTREE.get()).getAmplifier();
            // 倍率不能小于 0：效果等级还可能被野兽健壮这类附魔抬高，负的伤害量会变成回血
            int level = ConfigLoader.capEffectLevel(amplifier + 1, ConfigLoader.erdtreeProtectionMaxLevel);
            evt.setAmount(evt.getAmount() * Math.max(0.0f, 1 - level * 0.2f));
        }
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return true;
    }
}