package pers.roinflam.carianstyle.utils.helper.task;

import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.event.ServerTickEvent;

import javax.annotation.Nonnull;

// 同一档的监听按类名排先后，本类要排在 DamageOverTimeManager 之后，改名时别挪出这个包
@EventBusSubscriber
public final class SynchronizationTaskTicker {

    private SynchronizationTaskTicker() {
    }

    @SubscribeEvent
    public static void onServerTick(@Nonnull ServerTickEvent.Pre evt) {
        SynchronizationTask.onServerTick(evt);
    }
}
