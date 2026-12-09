package pers.roinflam.carianstyle.network;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.event.MobEffectEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.init.CarianStylePotion;

import javax.annotation.Nonnull;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 原版只在开始追踪实体时同步一次它的效果，之后中途加上的冻伤（月光剑、辉石冰块）观察者收不到，客户端对怪物 hasEffect(FROSTBITE) 不可靠。
// 渲染那边 hasEffect 和 shouldRenderEffect 一起判，这条同步失效时也不至于全看不见。
@EventBusSubscriber
public final class FrostbiteSyncHandler {

    // 不能和别的同步重号：1~3 自定义火焰、4 隐身、5 猩红腐败、6 重力力场
    public static final int FROSTBITE_SERIAL = 7;

    private FrostbiteSyncHandler() {
    }

    private static boolean isFrostbite(MobEffect effect) {
        return effect != null && effect == CarianStylePotion.FROSTBITE.get();
    }

    @SubscribeEvent
    public static void onAdded(@Nonnull MobEffectEvent.Added event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        MobEffectInstance inst = event.getEffectInstance();
        if (inst != null && isFrostbite(inst.getEffect())) {
            ClientSyncEffectManager.addEntity(entity, FROSTBITE_SERIAL);
        }
    }

    @SubscribeEvent
    public static void onRemove(@Nonnull MobEffectEvent.Remove event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        if (isFrostbite(event.getEffect())) {
            ClientSyncEffectManager.removeEntity(entity, FROSTBITE_SERIAL);
        }
    }

    @SubscribeEvent
    public static void onExpired(@Nonnull MobEffectEvent.Expired event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        MobEffectInstance inst = event.getEffectInstance();
        if (inst != null && isFrostbite(inst.getEffect())) {
            ClientSyncEffectManager.removeEntity(entity, FROSTBITE_SERIAL);
        }
    }
}
