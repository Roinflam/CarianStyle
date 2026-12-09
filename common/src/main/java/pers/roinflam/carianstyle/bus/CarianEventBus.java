package pers.roinflam.carianstyle.bus;

import java.lang.invoke.CallSite;
import java.lang.invoke.LambdaMetafactory;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

// 语义照 NeoForge / Forge 的总线：同档先按 order、再按登记先后；父类上的监听收得到子类事件。
// 同一个登记目标第二次 register 什么都不做：@EventBusSubscriber 加手动 register 的类不能变成每 tick 跑两次。
// 登记、注销在锁里改，监听表写时复制，分发不加锁；分发途中登记的只影响之后的分发。
// verifyProvided() 之后登记的监听，事件类没有平台在发就当场抛异常，不然它在这个平台上永远不会被调用，也没有任何提示。
public final class CarianEventBus {

    private static final Listener[][] EMPTY = new Listener[EventPriority.values().length][0];
    private static final String CLIENT_EVENT_PACKAGE = "pers.roinflam.carianstyle.event.client.";

    private final Object lock = new Object();
    /** 全部监听，写时复制；只在锁里替换。 */
    private volatile Listener[] all = new Listener[0];
    /** 已登记的目标（类对象、实例、{@link #on} 返回的句柄），按身份去重。只在锁里读写。 */
    private final Map<Object, Boolean> targets = new IdentityHashMap<>();
    private volatile Map<Class<?>, Listener[][]> tables = new ConcurrentHashMap<>();
    private long nextSeq;

    private final Set<Class<?>> provided = new LinkedHashSet<>();
    private volatile boolean strict;

    public void register(Class<?> type) {
        Objects.requireNonNull(type, "type");
        synchronized (lock) {
            if (targets.containsKey(type)) {
                return;
            }
            List<Listener> found = scan(type, null);
            commit(type, found);
        }
    }

    public void register(Object instance) {
        Objects.requireNonNull(instance, "instance");
        if (instance instanceof Class<?> c) {
            register(c);
            return;
        }
        synchronized (lock) {
            if (targets.containsKey(instance)) {
                return;
            }
            List<Listener> found = scan(instance.getClass(), instance);
            commit(instance, found);
        }
    }

    public <T extends Event> Handle on(Class<T> eventType, EventPriority priority, boolean receiveCanceled,
                                       Consumer<? super T> handler) {
        return on(eventType, priority, receiveCanceled, 0, handler);
    }

    @SuppressWarnings("unchecked")
    public <T extends Event> Handle on(Class<T> eventType, EventPriority priority, boolean receiveCanceled, int order,
                                       Consumer<? super T> handler) {
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(priority, "priority");
        Objects.requireNonNull(handler, "handler");
        if (!Event.class.isAssignableFrom(eventType)) {
            throw new IllegalArgumentException("不是本模组总线的事件类：" + eventType.getName());
        }
        Handle handle = new Handle(this);
        synchronized (lock) {
            Listener l = new Listener(eventType, priority, receiveCanceled, order, nextSeq++,
                    (Consumer<Object>) handler, handle, "on:" + handler.getClass().getName());
            commit(handle, List.of(l));
        }
        return handle;
    }

    public void unregister(Object target) {
        Objects.requireNonNull(target, "target");
        synchronized (lock) {
            if (targets.remove(target) == null) {
                return;
            }
            List<Listener> keep = new ArrayList<>(all.length);
            for (Listener l : all) {
                if (l.target != target) {
                    keep.add(l);
                }
            }
            all = keep.toArray(new Listener[0]);
            tables = new ConcurrentHashMap<>();
        }
    }

    private void commit(Object target, List<Listener> found) {
        if (strict) {
            List<String> missing = new ArrayList<>();
            for (Listener l : found) {
                if (!isProvided(l.eventType)) {
                    missing.add(describeMissing(l));
                }
            }
            if (!missing.isEmpty()) {
                throw new IllegalStateException(missingMessage(missing));
            }
        }
        targets.put(target, Boolean.TRUE);
        if (found.isEmpty()) {
            return;
        }
        Listener[] next = Arrays.copyOf(all, all.length + found.size());
        for (int i = 0; i < found.size(); i++) {
            next[all.length + i] = found.get(i);
        }
        all = next;
        tables = new ConcurrentHashMap<>();
    }

    private List<Listener> scan(Class<?> type, Object instance) {
        boolean wantStatic = instance == null;
        EventBusSubscriber sub = type.getAnnotation(EventBusSubscriber.class);
        boolean bothSides = sub == null || sub.side() == EventBusSubscriber.Side.BOTH;

        // 和 NeoForge 的总线一样只看这个类自己声明的方法，父类、接口上不许有监听：
        // 否则父类的 public static 监听会跟着每个子类再登记一遍，同一个方法一次事件跑两次
        checkSupertypes(type, type.getSuperclass());
        for (Class<?> i : type.getInterfaces()) {
            checkSupertypes(type, i);
        }
        Method[] methods = type.getDeclaredMethods();
        for (Method m : methods) {
            if (m.isAnnotationPresent(SubscribeEvent.class) && !Modifier.isPublic(m.getModifiers())) {
                throw new IllegalArgumentException("监听方法必须是 public：" + m);
            }
        }
        // getDeclaredMethods() 的顺序 JVM 不保证；按方法名、再按描述符排，登记顺序才是确定的
        Arrays.sort(methods, Comparator.comparing(Method::getName).thenComparing(CarianEventBus::descriptor));
        List<Listener> out = new ArrayList<>();
        for (Method m : methods) {
            SubscribeEvent s = m.getAnnotation(SubscribeEvent.class);
            if (s == null) {
                continue;
            }
            boolean isStatic = Modifier.isStatic(m.getModifiers());
            if (wantStatic && !isStatic) {
                throw new IllegalArgumentException("用类对象登记时监听方法必须是 static：" + m
                        + "（要么改成 static，要么用实例登记）");
            }
            if (!wantStatic && isStatic) {
                throw new IllegalArgumentException("用实例登记时监听方法不能是 static：" + m
                        + "（要么改成实例方法，要么用 register(" + type.getSimpleName() + ".class)）");
            }
            if (m.getParameterCount() != 1 || !Event.class.isAssignableFrom(m.getParameterTypes()[0])) {
                throw new IllegalArgumentException("监听方法必须只有一个参数、类型是本模组总线的事件：" + m);
            }
            Class<?> eventType = m.getParameterTypes()[0];
            if (bothSides && eventType.getName().startsWith(CLIENT_EVENT_PACKAGE)) {
                // 客户端事件类的成员是客户端类型，双端订阅类引用它，在 Fabric 专用服上取签名就 NoClassDefFoundError
                throw new IllegalArgumentException("双端订阅类不能监听客户端事件，改成 @EventBusSubscriber(side = CLIENT) 的类：" + m);
            }
            out.add(new Listener(eventType, s.priority(), s.receiveCanceled(), s.order(), nextSeq++,
                    makeInvoker(m, instance), instance == null ? type : instance,
                    m.getDeclaringClass().getName() + "#" + m.getName() + descriptor(m)));
        }
        if (out.isEmpty()) {
            throw new IllegalArgumentException(type.getName() + " 没有带 @SubscribeEvent 的"
                    + (wantStatic ? " static " : "实例") + "方法，却被登记到了总线上");
        }
        return out;
    }

    private static void checkSupertypes(Class<?> registered, Class<?> type) {
        if (type == null || type == Object.class) {
            return;
        }
        for (Method m : type.getDeclaredMethods()) {
            if (m.isAnnotationPresent(SubscribeEvent.class)) {
                throw new IllegalArgumentException("登记的是 " + registered.getName() + "，但它的父类型 " + type.getName()
                        + " 上有监听方法 " + m + "；监听只能写在被登记的类自己身上");
            }
        }
        checkSupertypes(registered, type.getSuperclass());
        for (Class<?> i : type.getInterfaces()) {
            checkSupertypes(registered, i);
        }
    }

    private static String descriptor(Method m) {
        return MethodType.methodType(m.getReturnType(), m.getParameterTypes()).toMethodDescriptorString();
    }

    @SuppressWarnings("unchecked")
    private static Consumer<Object> makeInvoker(Method m, Object instance) {
        try {
            MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(m.getDeclaringClass(), MethodHandles.lookup());
            MethodHandle mh = lookup.unreflect(m);
            MethodType erased = MethodType.methodType(void.class, Object.class);
            MethodType actual = MethodType.methodType(void.class, m.getParameterTypes()[0]);
            if (instance == null) {
                CallSite cs = LambdaMetafactory.metafactory(lookup, "accept",
                        MethodType.methodType(Consumer.class), erased, mh, actual);
                return (Consumer<Object>) cs.getTarget().invoke();
            }
            CallSite cs = LambdaMetafactory.metafactory(lookup, "accept",
                    MethodType.methodType(Consumer.class, m.getDeclaringClass()), erased, mh, actual);
            return (Consumer<Object>) cs.getTarget().invoke(instance);
        } catch (Throwable t) {
            // 生成不了调用点（类加载器、模块可见性之类）就退回反射：慢，但行为一样；监听抛的异常原样往外抛
            m.setAccessible(true);
            return e -> {
                try {
                    m.invoke(instance, e);
                } catch (InvocationTargetException ex) {
                    throw sneaky(ex.getCause());
                } catch (IllegalAccessException ex) {
                    throw new IllegalStateException(ex);
                }
            };
        }
    }

    @SuppressWarnings("unchecked")
    private static <X extends Throwable> RuntimeException sneaky(Throwable t) throws X {
        throw (X) t;
    }

    // 监听已声明的事件类本身或它的父类才算有人发；只监听某个子类的不算，平台发的是声明的那个类
    public void provide(Class<?>... eventTypes) {
        synchronized (lock) {
            for (Class<?> c : eventTypes) {
                if (!Event.class.isAssignableFrom(c)) {
                    throw new IllegalArgumentException("不是本模组总线的事件类：" + c.getName());
                }
                provided.add(c);
            }
        }
    }

    // 调过之后不论有没有抛都进入严格模式，之后登记的监听当场检查
    public void verifyProvided() {
        synchronized (lock) {
            strict = true;
            List<String> missing = new ArrayList<>();
            for (Listener l : all) {
                if (!isProvided(l.eventType)) {
                    missing.add(describeMissing(l));
                }
            }
            if (!missing.isEmpty()) {
                throw new IllegalStateException(missingMessage(missing));
            }
        }
    }

    public boolean isProvided(Class<?> listenedType) {
        synchronized (lock) {
            for (Class<?> p : provided) {
                if (listenedType.isAssignableFrom(p)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static String describeMissing(Listener l) {
        return l.name + " 监听的 " + l.eventType.getName();
    }

    private static String missingMessage(List<String> missing) {
        return "这些监听的事件在当前平台上没有转发，监听永远不会被调用（平台转发层漏登记了，或这个事件这个平台没有）：\n  "
                + String.join("\n  ", missing);
    }

    public <T extends Event> T post(T event) {
        Listener[][] t = table(event.getClass());
        if (t == EMPTY) {
            return event;
        }
        ICancellableEvent c = event instanceof ICancellableEvent cc ? cc : null;
        for (Listener[] ls : t) {
            dispatch(ls, event, c);
        }
        return event;
    }

    /**
     * 只分发一档。NeoForge / Forge 的转发层在平台事件的同一档里调它，
     * 本模组的监听和平台上别的模组的监听之间的先后、改值、取消就和直接挂在平台总线上一样。
     */
    public void postPhase(Event event, EventPriority priority) {
        Listener[] ls = table(event.getClass())[priority.ordinal()];
        if (ls.length != 0) {
            dispatch(ls, event, event instanceof ICancellableEvent cc ? cc : null);
        }
    }

    /**
     * 取某个事件类（实际分发时的类）此刻的分档监听表。之后的登记 / 注销不影响拿到的这份。
     * 转发层在最高档取一次、五档都按它分发，和平台总线「一次分发用同一份监听表」一致；
     * 不然分发途中挂上的监听会从中途某一档开始收到这次事件。
     */
    public Snapshot snapshot(Class<? extends Event> eventClass) {
        Listener[][] t = table(eventClass);
        return t == EMPTY ? Snapshot.NONE : new Snapshot(t);
    }

    public void postPhase(Event event, EventPriority priority, Snapshot snapshot) {
        Listener[] ls = snapshot.table[priority.ordinal()];
        if (ls.length != 0) {
            dispatch(ls, event, event instanceof ICancellableEvent cc ? cc : null);
        }
    }

    public int onlyPhase(Class<? extends Event> eventClass) {
        Listener[][] t = table(eventClass);
        if (t == EMPTY) {
            return NO_PHASE;
        }
        int only = NO_PHASE;
        for (int i = 0; i < t.length; i++) {
            if (t[i].length != 0) {
                if (only != NO_PHASE) {
                    return MANY_PHASES;
                }
                only = i;
            }
        }
        return only;
    }

    public static final int NO_PHASE = -1;
    public static final int MANY_PHASES = -2;

    public <P> void postPhase(Class<? extends Event> eventClass, EventPriority priority, P source,
                              Function<P, ? extends Event> wrap) {
        Listener[] ls = table(eventClass)[priority.ordinal()];
        if (ls.length != 0) {
            Event event = wrap.apply(source);
            dispatch(ls, event, event instanceof ICancellableEvent cc ? cc : null);
        }
    }

    public boolean hasListeners(Class<? extends Event> eventClass) {
        return table(eventClass) != EMPTY;
    }

    private static void dispatch(Listener[] ls, Event event, ICancellableEvent c) {
        for (Listener l : ls) {
            if (c != null && !l.receiveCanceled && c.isCanceled()) {
                continue;
            }
            l.invoker.accept(event);
        }
    }

    private Listener[][] table(Class<?> eventClass) {
        Listener[][] t = tables.get(eventClass);
        if (t != null) {
            return t;
        }
        synchronized (lock) {
            // 在锁里建表并放进当前这张缓存：登记也在锁里换缓存，所以不会把旧表放进新缓存
            Map<Class<?>, Listener[][]> cache = tables;
            t = cache.get(eventClass);
            if (t != null) {
                return t;
            }
            int n = EventPriority.values().length;
            List<List<Listener>> buckets = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                buckets.add(new ArrayList<>());
            }
            boolean any = false;
            for (Listener l : all) {
                if (l.eventType.isAssignableFrom(eventClass)) {
                    buckets.get(l.priority.ordinal()).add(l);
                    any = true;
                }
            }
            if (!any) {
                t = EMPTY;
            } else {
                t = new Listener[n][];
                for (int i = 0; i < n; i++) {
                    List<Listener> b = buckets.get(i);
                    b.sort(ORDER);
                    t[i] = b.toArray(new Listener[0]);
                }
            }
            cache.put(eventClass, t);
            return t;
        }
    }

    private static final Comparator<Listener> ORDER =
            Comparator.comparingInt((Listener l) -> l.order).thenComparingLong(l -> l.seq);

    public List<String> dump(Class<?> eventClass) {
        List<String> out = new ArrayList<>();
        Listener[][] t = table(eventClass);
        EventPriority[] ps = EventPriority.values();
        for (int i = 0; i < t.length; i++) {
            for (int j = 0; j < t[i].length; j++) {
                Listener l = t[i][j];
                out.add(i + "-" + ps[i] + "\t" + String.format("%03d", j) + "\t" + l.name + "\t" + l.receiveCanceled
                        + "\t" + l.order);
            }
        }
        return out;
    }

    private record Listener(Class<?> eventType, EventPriority priority, boolean receiveCanceled, int order, long seq,
                            Consumer<Object> invoker, Object target, String name) {
    }

    public static final class Snapshot {
        static final Snapshot NONE = new Snapshot(EMPTY);
        private final Listener[][] table;

        private Snapshot(Listener[][] table) {
            this.table = table;
        }

        public boolean isEmpty() {
            return this == NONE;
        }
    }

    public static final class Handle implements Runnable {
        private final CarianEventBus bus;

        private Handle(CarianEventBus bus) {
            this.bus = bus;
        }

        @Override
        public void run() {
            bus.unregister(this);
        }
    }
}
