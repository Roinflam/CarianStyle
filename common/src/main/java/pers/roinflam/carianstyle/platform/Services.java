package pers.roinflam.carianstyle.platform;

import java.util.ArrayList;
import java.util.List;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;

// ServiceLoader 用接口自己的类加载器：各加载器上接口和实现都由加载模组的那个类加载器载入；线程上下文类加载器在服务端、渲染、工作线程上各不一样，不用。
// 实现必须正好一个：没有是平台模块没登记或漏打了 META-INF/services，多个是两个平台的实现混进了同一个 jar，都直接抛异常。
// ClientPlatform 取之前先判进程：实现类引用客户端类，专用服上的报错会出在离调用点很远的地方。
public final class Services {

    private static volatile Platform platform;
    private static volatile PlatformRegistry registry;
    private static volatile PlatformNetwork network;
    private static volatile ClientPlatform client;

    private Services() {
    }

    public static Platform platform() {
        Platform p = platform;
        if (p == null) {
            synchronized (Services.class) {
                p = platform;
                if (p == null) {
                    platform = p = load(Platform.class);
                }
            }
        }
        return p;
    }

    public static PlatformRegistry registry() {
        PlatformRegistry r = registry;
        if (r == null) {
            synchronized (Services.class) {
                r = registry;
                if (r == null) {
                    registry = r = load(PlatformRegistry.class);
                }
            }
        }
        return r;
    }

    public static PlatformNetwork network() {
        PlatformNetwork n = network;
        if (n == null) {
            synchronized (Services.class) {
                n = network;
                if (n == null) {
                    network = n = load(PlatformNetwork.class);
                }
            }
        }
        return n;
    }

    public static ClientPlatform client() {
        ClientPlatform c = client;
        if (c == null) {
            if (!platform().isClient()) {
                throw new IllegalStateException("专用服上不能取客户端平台实现：调用方是只该在客户端运行的代码");
            }
            synchronized (Services.class) {
                c = client;
                if (c == null) {
                    client = c = load(ClientPlatform.class);
                }
            }
        }
        return c;
    }

    // 不公开：注册器这类有状态的实现，另建一个实例，在上面声明的内容不会挂上总线
    static <T> T load(Class<T> type) {
        List<T> found = new ArrayList<>(1);
        try {
            for (T impl : ServiceLoader.load(type, type.getClassLoader())) {
                found.add(impl);
            }
        } catch (ServiceConfigurationError | LinkageError e) {
            // LinkageError：实现类引用的类在这个进程里不存在（比如客户端实现被拿到专用服上）
            throw new IllegalStateException("平台实现建不出来：" + type.getName(), e);
        }
        if (found.isEmpty()) {
            throw new IllegalStateException("找不到平台实现：" + type.getName()
                    + "（平台模块的 META-INF/services 里没有登记）");
        }
        if (found.size() > 1) {
            List<String> names = new ArrayList<>(found.size());
            for (T impl : found) {
                names.add(impl.getClass().getName());
            }
            throw new IllegalStateException("平台实现不止一个：" + type.getName() + " -> " + names);
        }
        return found.get(0);
    }
}
