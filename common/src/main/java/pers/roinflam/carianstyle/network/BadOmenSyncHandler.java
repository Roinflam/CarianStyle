package pers.roinflam.carianstyle.network;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.event.MobEffectEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.init.CarianStylePotion;

import javax.annotation.Nonnull;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 原版只把效果完整同步给玩家自己，别的实体被追踪之后的效果变化不再下发，客户端对怪物 hasEffect(BAD_OMEN) 不可靠。
// 噩兆的加成看目标身上有没有噩兆，不同步的话玩家看不出下一击吃不吃加成。
@EventBusSubscriber
public final class BadOmenSyncHandler {

    // 不能和别的同步重号：1~3 自定义火焰、4 隐身、5 猩红腐败、6 重力力场、7 冻伤、8 出血、9 切腹、10 睡眠
    public static final int BAD_OMEN_SERIAL = 11;

    private BadOmenSyncHandler() {
    }

    private static boolean isBadOmen(MobEffect effect) {
        return effect != null && effect == CarianStylePotion.BAD_OMEN.get();
    }

    @SubscribeEvent
    public static void onAdded(@Nonnull MobEffectEvent.Added event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        MobEffectInstance inst = event.getEffectInstance();
        if (inst != null && isBadOmen(inst.getEffect())) {
            ClientSyncEffectManager.addEntity(entity, BAD_OMEN_SERIAL);
        }
    }

    @SubscribeEvent
    public static void onRemove(@Nonnull MobEffectEvent.Remove event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        if (isBadOmen(event.getEffect())) {
            ClientSyncEffectManager.removeEntity(entity, BAD_OMEN_SERIAL);
        }
    }

    @SubscribeEvent
    public static void onExpired(@Nonnull MobEffectEvent.Expired event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        MobEffectInstance inst = event.getEffectInstance();
        if (inst != null && isBadOmen(inst.getEffect())) {
            ClientSyncEffectManager.removeEntity(entity, BAD_OMEN_SERIAL);
        }
    }
}
