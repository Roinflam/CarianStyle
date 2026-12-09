package pers.roinflam.carianstyle.potion;

import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.base.potion.icon.IconBase;
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.utils.util.EntityLivingUtil;

import javax.annotation.Nonnull;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.LivingTickEvent;

@EventBusSubscriber
public class MobEffectGravitas extends IconBase {

    public MobEffectGravitas(boolean isBadEffectIn, int liquidColorIn) {
        super(isBadEffectIn ? MobEffectCategory.HARMFUL : MobEffectCategory.BENEFICIAL, liquidColorIn);

        this.addAttributeModifier(
                Attributes.ATTACK_SPEED,
                "64dd94d7-8d83-122b-82be-0c52223463ca",
                -0.01,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
        this.addAttributeModifier(
                Attributes.MOVEMENT_SPEED,
                "53878b9c-1134-c379-59c4-391599537f5e",
                -0.01,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
        this.addAttributeModifier(
                Attributes.FLYING_SPEED,
                "710bd865-953f-ed1a-facf-eba7de0ce330",
                -0.01,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
    }

    @SubscribeEvent
    public static void onLivingUpdate(@Nonnull LivingTickEvent evt) {
        LivingEntity entityLiving = evt.getEntity();
        if (entityLiving.hasEffect(CarianStylePotion.GRAVITAS.get())) {
            EntityLivingUtil.setJumped(entityLiving);
        }
    }
}