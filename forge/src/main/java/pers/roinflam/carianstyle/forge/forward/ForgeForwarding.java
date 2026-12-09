package pers.roinflam.carianstyle.forge.forward;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import pers.roinflam.carianstyle.bus.CarianBus;
import pers.roinflam.carianstyle.bus.Event;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.PhasedForwarder;
import pers.roinflam.carianstyle.forge.forward.client.ForgeClientForwards;

import javax.annotation.Nullable;
import java.util.function.Function;

// 每种 Forge 事件在五档上各挂一个 receiveCanceled 的监听、每档只转这一档，本模组监听和别的模组监听之间的先后、改值、取消都和直接挂在 Forge 总线上一样。
// 五档全挂，不按现在有没有监听省，否则以后新监听用了没挂的档位会静默不触发。
// 尽量早装，转发监听在同档里的位置才和直接挂在 Forge 总线上差不多。
public final class ForgeForwarding {

    private static boolean installed;

    private ForgeForwarding() {
    }

    public static synchronized void install(Dist dist, IEventBus modEventBus) {
        if (installed) {
            return;
        }
        installed = true;
        ForgeLogicForwards.install();
        if (dist.isClient()) {
            ForgeClientForwards.install();
        }
        modEventBus.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, false,
                FMLLoadCompleteEvent.class, e -> CarianBus.verifyProvided());
    }

    // Forge 总线把子类事件也分发给父类的监听，所以 platformType 的子类事件同样经过这里
    public static <P extends net.minecraftforge.eventbus.api.Event, W extends Event> void forward(
            Class<P> platformType, Class<? extends Event> busType, Class<W> wrapperType, Function<P, W> wrap) {
        Target<P> target = target(busType, wrapperType, wrap);
        // 有的服务端的事件总线在五档之外另加优先级，按名字对，多出来的不挂
        for (EventPriority phase : EventPriority.values()) {
            net.minecraftforge.eventbus.api.EventPriority p = net.minecraftforge.eventbus.api.EventPriority.valueOf(phase.name());
            MinecraftForge.EVENT_BUS.addListener(p, true, platformType, e -> target.forwarder.phase(e, phase));
        }
        CarianBus.provide(busType);
    }

    public static <P extends TickEvent> void forwardTick(Class<P> platformType, @Nullable Target<P> start, @Nullable Target<P> end) {
        for (EventPriority phase : EventPriority.values()) {
            net.minecraftforge.eventbus.api.EventPriority p = net.minecraftforge.eventbus.api.EventPriority.valueOf(phase.name());
            MinecraftForge.EVENT_BUS.addListener(p, true, platformType, e -> {
                Target<P> t = e.phase == TickEvent.Phase.START ? start : end;
                if (t != null) {
                    t.forwarder.phase(e, phase);
                }
            });
        }
        if (start != null) {
            CarianBus.provide(start.busType);
        }
        if (end != null) {
            CarianBus.provide(end.busType);
        }
    }

    public static <P, W extends Event> Target<P> target(Class<? extends Event> busType, Class<W> wrapperType, Function<P, W> wrap) {
        if (!busType.isAssignableFrom(wrapperType)) {
            throw new IllegalArgumentException(wrapperType.getName() + " 不是 " + busType.getName() + " 的子类");
        }
        return new Target<>(busType, new PhasedForwarder<>(CarianBus.get(), wrapperType, wrap));
    }

    public static final class Target<P> {
        final Class<? extends Event> busType;
        final PhasedForwarder<P, ?> forwarder;

        private Target(Class<? extends Event> busType, PhasedForwarder<P, ?> forwarder) {
            this.busType = busType;
            this.forwarder = forwarder;
        }
    }
}
