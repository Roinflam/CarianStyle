package pers.roinflam.carianstyle.base.potion;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nonnull;

public abstract class PotionBase extends MobEffect {

    protected PotionBase(@Nonnull MobEffectCategory category, int liquidColor) {
        super(category, liquidColor);
    }

    @Override
    public void applyEffectTick(@Nonnull LivingEntity entity, int amplifier) {
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return duration % 20 == 0;
    }
}