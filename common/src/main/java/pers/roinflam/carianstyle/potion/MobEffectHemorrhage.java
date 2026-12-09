package pers.roinflam.carianstyle.potion;

import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.base.potion.icon.IconBase;
import pers.roinflam.carianstyle.enchantment.recollect.EnchantmentTimeReversal;
import pers.roinflam.carianstyle.source.NewDamageSource;

import javax.annotation.Nonnull;

public class MobEffectHemorrhage extends IconBase {

    // 要穿过护甲和各种减伤后仍然致死；不用 Float.MAX_VALUE，后面的伤害计算会溢出成 NaN
    private static final float LETHAL_DAMAGE_MULTIPLIER = 10.0f;

    public MobEffectHemorrhage(boolean isBadEffectIn, int liquidColorIn) {
        super(isBadEffectIn ? MobEffectCategory.HARMFUL : MobEffectCategory.BENEFICIAL, liquidColorIn);
    }

    @Override
    public void applyEffectTick(@Nonnull LivingEntity entityLivingBaseIn, int amplifier) {
        // 客户端也会跑 applyEffectTick；客户端走到致死，Player.die 掉落时 getServer() 为 null 会崩
        if (entityLivingBaseIn.level().isClientSide) {
            return;
        }

        // 回溯无敌期间不掉血：直扣血量拦不到，致死那一击的 10 倍最大生命还会被算进储存伤害
        if (EnchantmentTimeReversal.isReversing(entityLivingBaseIn)) {
            return;
        }

        float damage = entityLivingBaseIn.getMaxHealth() * (0.07f + 0.01f * amplifier) / 30;

        if (entityLivingBaseIn.getHealth() - damage * 2 > 0) {
            // 直扣血量不走 hurt()：每秒 20 次走伤害管线，受击类附魔也会跟着各触发 20 次
            entityLivingBaseIn.setHealth(entityLivingBaseIn.getHealth() - damage);
        } else {
            // 致死这一下走 hurt()，不死图腾和免死类附魔才有机会生效
            entityLivingBaseIn.hurt(
                    NewDamageSource.hemorrhage(entityLivingBaseIn.level()),
                    entityLivingBaseIn.getMaxHealth() * LETHAL_DAMAGE_MULTIPLIER
            );
        }
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return true;
    }
}
