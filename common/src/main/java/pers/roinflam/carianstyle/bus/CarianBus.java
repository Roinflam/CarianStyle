package pers.roinflam.carianstyle.bus;

import java.util.List;
import java.util.function.Consumer;

// 订阅类标 @EventBusSubscriber、方法标 @SubscribeEvent（public static，一个事件参数），平台入口按构建时的订阅清单逐个 register。
// post 一次跑完五档，给 Fabric 侧和模组自己发的事件用；NeoForge / Forge 的转发层在平台事件的每一档里调 postPhase。
public final class CarianBus {

    private static final CarianEventBus BUS = new CarianEventBus();

    private CarianBus() {
    }

    public static CarianEventBus get() {
        return BUS;
    }

    public static void register(Class<?> type) {
        BUS.register(type);
    }

    public static void register(Object instance) {
        BUS.register(instance);
    }

    public static void unregister(Object target) {
        BUS.unregister(target);
    }

    public static <T extends Event> CarianEventBus.Handle on(Class<T> eventType, EventPriority priority,
                                                             boolean receiveCanceled, Consumer<? super T> handler) {
        return BUS.on(eventType, priority, receiveCanceled, handler);
    }

    public static <T extends Event> T post(T event) {
        return BUS.post(event);
    }

    public static void postPhase(Event event, EventPriority priority) {
        BUS.postPhase(event, priority);
    }

    public static boolean hasListeners(Class<? extends Event> eventClass) {
        return BUS.hasListeners(eventClass);
    }

    public static void provide(Class<?>... eventTypes) {
        BUS.provide(eventTypes);
    }

    public static void verifyProvided() {
        BUS.verifyProvided();
    }

    public static List<String> dump(Class<?> eventClass) {
        return BUS.dump(eventClass);
    }
}
