package pers.roinflam.carianstyle.scan;

import pers.roinflam.carianstyle.platform.Services;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

// 专用服上仅客户端的订阅类连加载都不能发生（会找不到客户端类），所以先按端过滤再加载。
// 登记顺序就是清单顺序（按类名排序），两个平台上同一档监听的先后才一致。
// 每一端只许登记一次，第二次调用说明入口写重了。
public final class CarianSubscribers {

    private static final Set<SubscriberSide> DONE = EnumSet.noneOf(SubscriberSide.class);

    private CarianSubscribers() {
    }

    public static synchronized List<Class<?>> register(SubscriberSide side, Consumer<Class<?>> registrar) {
        if (side == SubscriberSide.CLIENT && !Services.platform().isClient()) {
            throw new IllegalStateException("专用服上不登记仅客户端的订阅类");
        }
        return register(side, ScanIndex.subscribers(), registrar);
    }

    /** 测试和自检用：照给定的清单内容登记，不读资源、不判断进程。 */
    static synchronized List<Class<?>> register(SubscriberSide side, List<ScanIndex.Subscriber> entries,
                                                Consumer<Class<?>> registrar) {
        if (DONE.contains(side)) {
            throw new IllegalStateException(side + " 端的订阅类已经登记过了");
        }
        ClassLoader loader = CarianSubscribers.class.getClassLoader();
        List<Class<?>> registered = new ArrayList<>();
        for (ScanIndex.Subscriber entry : entries) {
            if (entry.side() != side) {
                continue;
            }
            Class<?> type;
            try {
                // 和平台自动登记订阅类时一样先初始化类：订阅类的静态块里可能有登记以外的准备工作
                type = Class.forName(entry.className(), true, loader);
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException("订阅清单里的类加载不到：" + entry.className(), e);
            }
            registrar.accept(type);
            registered.add(type);
        }
        // 全部登记完才记下：中途失败时重来会再报真正的原因，不会只报「已经登记过」（总线对同一个类重复登记什么都不做）
        DONE.add(side);
        return Collections.unmodifiableList(registered);
    }

    static synchronized void resetForTest() {
        DONE.clear();
    }
}
