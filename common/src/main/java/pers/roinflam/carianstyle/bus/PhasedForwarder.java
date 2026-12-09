package pers.roinflam.carianstyle.bus;

import com.google.common.collect.MapMaker;

import java.util.Objects;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

// 一个平台事件从最高档到最低档对应同一个包装对象：有的监听按事件对象身份缓存中间结果，换了对象就对不上。
// 包装表用弱键并发表：单人游戏里客户端线程和内置服务端线程会同时经过这里；监听抛异常时走不到最低档，表项靠弱键回收。
// 包装对象只能弱引用平台事件（WeakEventRef），否则值拴住键，弱键白设。
// 最高档取一份监听表快照，五档都按它分发，和平台总线整次分发用同一份表一致。
public final class PhasedForwarder<P, W extends Event> {

    private final CarianEventBus bus;
    private final Class<W> wrapperType;
    private final Function<P, W> wrap;
    private final ConcurrentMap<P, Frame<W>> live = new MapMaker().weakKeys().makeMap();
    // 为 0 时后面几档不用查表。监听抛异常时这个数减不回去，只是少了这条捷径，结果不受影响
    private final AtomicInteger frames = new AtomicInteger();

    public PhasedForwarder(CarianEventBus bus, Class<W> wrapperType, Function<P, W> wrap) {
        this.bus = Objects.requireNonNull(bus, "bus");
        this.wrapperType = Objects.requireNonNull(wrapperType, "wrapperType");
        this.wrap = Objects.requireNonNull(wrap, "wrap");
    }

    public void phase(P platformEvent, EventPriority priority) {
        if (priority == EventPriority.HIGHEST) {
            Frame<W> outer = frames.get() == 0 ? null : live.get(platformEvent);
            // 监听全在同一档（tick 类事件都是 NORMAL，换目标、击退只有最高档）：只建一个包装，用不着跨档对上同一个对象，
            // 不进表、不建帧，到那一档直接分发（见下面没有帧的那条路）。这类事件每个生物每 tick 都可能来一次，进表太贵
            if (outer == null) {
                int only = bus.onlyPhase(wrapperType);
                if (only > EventPriority.HIGHEST.ordinal()) {
                    return;
                }
                if (only == EventPriority.HIGHEST.ordinal()) {
                    bus.postPhase(wrapperType, priority, platformEvent, wrap);
                    return;
                }
            }
            CarianEventBus.Snapshot snap = bus.snapshot(wrapperType);
            if (snap.isEmpty() && outer == null) {
                return;
            }
            // 没有监听但外层还有帧（重入）时也压一个空帧，免得内层后几档拿外层的包装去分发
            Frame<W> f = new Frame<>(snap.isEmpty() ? null : wrap.apply(platformEvent), snap, outer);
            live.put(platformEvent, f);
            frames.incrementAndGet();
            if (f.wrapper != null) {
                bus.postPhase(f.wrapper, priority, snap);
            }
            return;
        }
        Frame<W> f = frames.get() == 0 ? null : live.get(platformEvent);
        if (f == null) {
            // 没有帧：最高档时监听全在某一档，或者根本没有监听。按此刻的表分发这一档，空档不建包装。
            // 和帧那条路差在分发途中改了监听表时：新挂的这次就可能收到，各档也可能各拿一个包装
            bus.postPhase(wrapperType, priority, platformEvent, wrap);
            return;
        }
        try {
            if (f.wrapper != null) {
                bus.postPhase(f.wrapper, priority, f.snapshot);
            }
        } finally {
            if (priority == EventPriority.LOWEST) {
                if (f.prev == null) {
                    live.remove(platformEvent, f);
                } else {
                    live.replace(platformEvent, f, f.prev);
                }
                frames.decrementAndGet();
            }
        }
    }

    /** 表里现在还有几项（弱键已回收但没清理的可能也算在内）。只给测试看。 */
    public int liveSize() {
        return live.size();
    }

    /** 某个平台事件现在（最内层）对应的包装对象，没有返回 null。只给测试看。 */
    public W liveWrapper(P platformEvent) {
        Frame<W> f = live.get(platformEvent);
        return f == null ? null : f.wrapper;
    }

    /** 一次分发（最高档到最低档）的状态。不用 record：出栈按身份比较，record 的 equals 会把两个空帧当成同一个。 */
    private static final class Frame<W> {
        final W wrapper;
        final CarianEventBus.Snapshot snapshot;
        final Frame<W> prev;

        Frame(W wrapper, CarianEventBus.Snapshot snapshot, Frame<W> prev) {
            this.wrapper = wrapper;
            this.snapshot = snapshot;
            this.prev = prev;
        }
    }
}
