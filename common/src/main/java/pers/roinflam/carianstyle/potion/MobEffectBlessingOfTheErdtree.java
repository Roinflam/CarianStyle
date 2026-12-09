package pers.roinflam.carianstyle.potion;

import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import pers.roinflam.carianstyle.base.potion.icon.IconBase;

import javax.annotation.Nonnull;

public class MobEffectBlessingOfTheErdtree extends IconBase {

    public MobEffectBlessingOfTheErdtree(boolean isBadEffectIn, int liquidColorIn) {
        super(isBadEffectIn ? MobEffectCategory.HARMFUL : MobEffectCategory.BENEFICIAL, liquidColorIn);

        this.addAttributeModifier(
                Attributes.MAX_HEALTH,
                "c407bffa-97df-adf8-51db-5681fdef4b8c",
                0.15,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return duration % 60 == 0;
    }

    @Override
    public void applyEffectTick(@Nonnull LivingEntity entityLivingBaseIn, int amplifier) {
        // 客户端也会跑 applyEffectTick，那边的治疗修正监听器都直接返回，算出的血量和服务端不一样，血条会闪跳
        if (entityLivingBaseIn.level().isClientSide) {
            return;
        }

        entityLivingBaseIn.heal(entityLivingBaseIn.getMaxHealth() * (amplifier + 1) * 0.04f);
    }
}
