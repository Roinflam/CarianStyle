package pers.roinflam.carianstyle.network;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.event.MobEffectEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.init.CarianStylePotion;

import javax.annotation.Nonnull;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 原版只在开始追踪实体时同步一次它的效果；睡眠几乎都加在正在交战的敌人身上，不同步的话旁观者和施法者一次都看不到。
// 被睡的人自己有失明（MobEffectSleep.applyEffectTick），这些视觉是给别人看的。
@EventBusSubscriber
public final class SleepSyncHandler {

    // 不能和别的同步重号：1~3 自定义火焰、4 隐身、5 猩红腐败、6 重力力场、7 冻伤、8 出血、9 切腹
    public static final int SLEEP_SERIAL = 10;

    private SleepSyncHandler() {
    }

    private static boolean isSleep(MobEffect effect) {
        return effect != null && effect == CarianStylePotion.SLEEP.get();
    }

    @SubscribeEvent
    public static void onAdded(@Nonnull MobEffectEvent.Added event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        MobEffectInstance inst = event.getEffectInstance();
        if (inst != null && isSleep(inst.getEffect())) {
            ClientSyncEffectManager.addEntity(entity, SLEEP_SERIAL);
        }
    }

    // 被打醒时 MobEffectSleep.onLivingDamage 调 removeEffect 也走这里，视觉跟着立刻消失
    @SubscribeEvent
    public static void onRemove(@Nonnull MobEffectEvent.Remove event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        if (isSleep(event.getEffect())) {
            ClientSyncEffectManager.removeEntity(entity, SLEEP_SERIAL);
        }
    }

    @SubscribeEvent
    public static void onExpired(@Nonnull MobEffectEvent.Expired event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        MobEffectInstance inst = event.getEffectInstance();
        if (inst != null && isSleep(inst.getEffect())) {
            ClientSyncEffectManager.removeEntity(entity, SLEEP_SERIAL);
        }
    }
}
