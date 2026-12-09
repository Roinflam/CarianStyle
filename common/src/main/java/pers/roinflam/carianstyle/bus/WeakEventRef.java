package pers.roinflam.carianstyle.bus;

import java.lang.ref.WeakReference;

// 只弱引用：包装对象是 PhasedForwarder 表里的值，值强引用键的话弱键永远回收不了。
// 分发结束后平台事件可能已被回收，再读会抛 IllegalStateException：监听不能把事件留到分发之外再读，要的值当场取出来。
public final class WeakEventRef<P> {

    private final WeakReference<P> ref;

    public WeakEventRef(P platformEvent) {
        this.ref = new WeakReference<>(platformEvent);
    }

    public P get() {
        P p = ref.get();
        if (p == null) {
            throw new IllegalStateException("平台事件已经分发完并被回收，不能在分发结束后再读写事件对象");
        }
        return p;
    }
}
