package pers.roinflam.carianstyle.network;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.event.MobEffectEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.init.CarianStylePotion;

import javax.annotation.Nonnull;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 原版只在开始追踪实体时同步一次它的效果，中途加的观察者收不到。
// 切腹加在自己身上，自己看靠 hasEffect 就够；这里只补看别的实体的那一档。
@EventBusSubscriber
public final class IncisionSyncHandler {

    // 不能和别的同步重号：1~3 自定义火焰、4 隐身、5 猩红腐败、6 重力力场、7 冻伤、8 出血
    public static final int INCISION_SERIAL = 9;

    private IncisionSyncHandler() {
    }

    private static boolean isIncision(MobEffect effect) {
        return effect != null && effect == CarianStylePotion.INCISION.get();
    }

    @SubscribeEvent
    public static void onAdded(@Nonnull MobEffectEvent.Added event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        MobEffectInstance inst = event.getEffectInstance();
        if (inst != null && isIncision(inst.getEffect())) {
            ClientSyncEffectManager.addEntity(entity, INCISION_SERIAL);
        }
    }

    @SubscribeEvent
    public static void onRemove(@Nonnull MobEffectEvent.Remove event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        if (isIncision(event.getEffect())) {
            ClientSyncEffectManager.removeEntity(entity, INCISION_SERIAL);
        }
    }

    @SubscribeEvent
    public static void onExpired(@Nonnull MobEffectEvent.Expired event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        MobEffectInstance inst = event.getEffectInstance();
        if (inst != null && isIncision(inst.getEffect())) {
            ClientSyncEffectManager.removeEntity(entity, INCISION_SERIAL);
        }
    }
}
