package pers.roinflam.carianstyle.potion;

import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import pers.roinflam.carianstyle.event.damage.LivingAttackEvent;
import pers.roinflam.carianstyle.event.LivingChangeTargetEvent;
import pers.roinflam.carianstyle.event.damage.LivingDamageEvent;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.base.potion.icon.IconBase;
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.utils.util.EntityLivingUtil;

import javax.annotation.Nonnull;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.LivingTickEvent;

@EventBusSubscriber
public class MobEffectSleep extends IconBase {

    // 比 BLINDNESS_REFRESH_THRESHOLD 多 20，每 20 刻补一次；不取更大，被打醒后残留的失明不超过 1.25 秒
    private static final int BLINDNESS_DURATION = 25;

    // 留 5 刻余量，服务器卡几刻失明也不会断
    private static final int BLINDNESS_REFRESH_THRESHOLD = 5;

    public MobEffectSleep(boolean isBadEffectIn, int liquidColorIn) {
        super(isBadEffectIn ? MobEffectCategory.HARMFUL : MobEffectCategory.BENEFICIAL, liquidColorIn);

        this.addAttributeModifier(
                Attributes.MOVEMENT_SPEED,
                "5d59080b-eda9-f5b7-1b3c-51568e5b6682",
                -1,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingChangeTarget(@Nonnull LivingChangeTargetEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        if (evt.getNewAboutToBeSetTarget() == null) {
            return;
        }

        if (!(evt.getEntity() instanceof Mob)) {
            return;
        }

        Mob entityLiving = (Mob) evt.getEntity();
        if (entityLiving.hasEffect(CarianStylePotion.SLEEP.get())) {
            evt.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingAttack(@Nonnull LivingAttackEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        if (!(evt.getSource().getEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity attacker = (LivingEntity) evt.getSource().getEntity();
        if (attacker.hasEffect(CarianStylePotion.SLEEP.get())) {
            evt.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingDamage(@Nonnull LivingDamageEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        if (!(evt.getSource().getEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity victim = evt.getEntity();
        if (victim.hasEffect(CarianStylePotion.SLEEP.get())) {
            int amplifier = victim.getEffect(CarianStylePotion.SLEEP.get()).getAmplifier();
            evt.setAmount(evt.getAmount() * 2 + evt.getAmount() * amplifier * 0.25f);
            victim.removeEffect(CarianStylePotion.SLEEP.get());
        }
    }

    // 不加客户端守卫：客户端会本地预测跳跃，不在客户端压住就会先跳起来再被服务端拉回
    @SubscribeEvent
    public static void onLivingUpdate(@Nonnull LivingTickEvent evt) {
        LivingEntity entityLiving = evt.getEntity();
        if (entityLiving.hasEffect(CarianStylePotion.SLEEP.get())) {
            EntityLivingUtil.setJumped(entityLiving);
        }
    }

    @Override
    public void applyEffectTick(@Nonnull LivingEntity entityLivingBaseIn, int amplifier) {
        // 失明只由服务端加再同步下去；客户端自己加的时长和服务端对不上，会被反复覆盖
        if (entityLivingBaseIn.level().isClientSide) {
            return;
        }

        // Forge 的 setTarget 不管传什么都会发一次全局 LivingChangeTargetEvent，而 target 大多数刻本来就是 null
        if (entityLivingBaseIn instanceof Mob mob && mob.getTarget() != null) {
            mob.setTarget(null);
        }

        // 剩余不够才补：每刻覆盖就每刻标脏发同步包，还会把别处来的长失明压短。
        // 刚睡着时 getEffect 为 null，当刻就补上，不会有还能看见的空窗
        MobEffectInstance blindness = entityLivingBaseIn.getEffect(MobEffects.BLINDNESS);
        if (blindness == null || blindness.getDuration() < BLINDNESS_REFRESH_THRESHOLD) {
            entityLivingBaseIn.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BLINDNESS_DURATION));
        }
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return true;
    }
}
