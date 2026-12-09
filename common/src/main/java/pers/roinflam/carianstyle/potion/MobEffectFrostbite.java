package pers.roinflam.carianstyle.potion;

import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import pers.roinflam.carianstyle.base.potion.icon.IconBase;
import pers.roinflam.carianstyle.source.NewDamageSource;

import javax.annotation.Nonnull;

public class MobEffectFrostbite extends IconBase {

    public MobEffectFrostbite(boolean isBadEffectIn, int liquidColorIn) {
        super(isBadEffectIn ? MobEffectCategory.HARMFUL : MobEffectCategory.BENEFICIAL, liquidColorIn);

        // UUID 不能和 MobEffectSleep 的移速修饰共用：同时挂着会互相覆盖，先移除的那个会把另一个也删掉
        this.addAttributeModifier(
                Attributes.MOVEMENT_SPEED,
                "a3e7f012-8b9c-4d6e-b1f0-3c7829d5a4e1",
                -0.075,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
    }

    @Override
    public void applyEffectTick(@Nonnull LivingEntity entityLivingBaseIn, int amplifier) {
        float damage = entityLivingBaseIn.getMaxHealth() * 0.0025f;
        damage += damage * amplifier;
        entityLivingBaseIn.hurt(NewDamageSource.frostbite(entityLivingBaseIn.level()), damage);
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return duration % 10 == 0;
    }
}
