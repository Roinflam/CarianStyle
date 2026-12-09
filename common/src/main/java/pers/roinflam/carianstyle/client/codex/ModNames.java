package pers.roinflam.carianstyle.client.codex;

import net.minecraft.network.chat.Component;
import pers.roinflam.carianstyle.platform.Services;

import javax.annotation.Nonnull;
import java.util.HashMap;
import java.util.Map;

// 只在客户端调：模组显示名经 Services.client() 取，专用服上调会抛异常。
// 模组列表运行期不变，按命名空间缓存一次就够。
public final class ModNames {

    private static final String VANILLA = "minecraft";

    private static final Map<String, String> CACHE = new HashMap<>();

    private ModNames() {
    }

    @Nonnull
    public static String displayName(@Nonnull String namespace) {
        return CACHE.computeIfAbsent(namespace, ns -> Services.client().modDisplayName(ns).orElse(ns));
    }

    @Nonnull
    public static Component displayComponent(@Nonnull String namespace) {
        return VANILLA.equals(namespace)
                ? Component.translatable("carianstyle.codex.foreign.vanilla")
                : Component.literal(displayName(namespace));
    }

    public static int order(@Nonnull String namespace) {
        return VANILLA.equals(namespace) ? 0 : 1;
    }

    public static int compare(@Nonnull String a, @Nonnull String b) {
        int byOrder = Integer.compare(order(a), order(b));
        if (byOrder != 0) {
            return byOrder;
        }
        // 按显示名而不是命名空间排：玩家看到的是显示名，
        // 按命名空间排和按显示名排在有中文名的模组上会得出不同结果
        return displayName(a).compareToIgnoreCase(displayName(b));
    }
}
