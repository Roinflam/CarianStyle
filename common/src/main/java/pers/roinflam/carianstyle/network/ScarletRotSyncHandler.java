package pers.roinflam.carianstyle.network;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.event.MobEffectEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.init.CarianStylePotion;

import javax.annotation.Nonnull;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 原版只在开始追踪实体时同步一次它的效果，战斗中给怪物加的猩红腐败观察者收不到，客户端 hasEffect(SCARLET_ROT) 仍为 false。
// Remove 被取消时这里照样发了移除；猩红腐败常被反复施加，下次 Added 会重新登记。
@EventBusSubscriber
public final class ScarletRotSyncHandler {

    // 不能和别的同步重号：1~3 自定义火焰、4 隐身
    public static final int SCARLET_ROT_SERIAL = 5;

    private ScarletRotSyncHandler() {
    }

    private static boolean isScarletRot(MobEffect effect) {
        return effect != null && effect == CarianStylePotion.SCARLET_ROT.get();
    }

    @SubscribeEvent
    public static void onAdded(@Nonnull MobEffectEvent.Added event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        MobEffectInstance inst = event.getEffectInstance();
        if (inst != null && isScarletRot(inst.getEffect())) {
            ClientSyncEffectManager.addEntity(entity, SCARLET_ROT_SERIAL);
        }
    }

    @SubscribeEvent
    public static void onRemove(@Nonnull MobEffectEvent.Remove event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        if (isScarletRot(event.getEffect())) {
            ClientSyncEffectManager.removeEntity(entity, SCARLET_ROT_SERIAL);
        }
    }

    @SubscribeEvent
    public static void onExpired(@Nonnull MobEffectEvent.Expired event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        MobEffectInstance inst = event.getEffectInstance();
        if (inst != null && isScarletRot(inst.getEffect())) {
            ClientSyncEffectManager.removeEntity(entity, SCARLET_ROT_SERIAL);
        }
    }
}