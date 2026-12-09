package pers.roinflam.carianstyle.visual;

import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 两端都要静态注册，客户端按 serialId 反查 Info，网络包里只传 serialId、层数、上限和是否冷却。
// 上限由读取器每次返回而不放进 Info：有的上限随附魔等级变。
public final class StackDisplayRegistry {

    // cooldown 为 true 时 count 是剩余冷却刻、max 是总冷却刻，HUD 画充能条，归零就消失。
    // max <= 0 时不画进度条。
    public record Stacks(int count, int max, boolean cooldown) {

        public static final Stacks NONE = new Stacks(0, 0, false);

        public Stacks(int count, int max) {
            this(count, max, false);
        }
    }

    @FunctionalInterface
    public interface StackProvider {
        Stacks getStacks(Player player);
    }

    // 只在服务端调用。门控查 ctx 里的快照，不要再自己调 getItemEnchantmentLevel 解析 NBT
    @FunctionalInterface
    public interface ContextualStackProvider {

        Stacks getStacks(Player player, EquipmentEnchantContext ctx);

        // 这个重载不共享快照，只给偶发的单点查询用；轮询里要走带 ctx 的那个
        default Stacks getStacks(Player player) {
            return getStacks(player, new EquipmentEnchantContext(player));
        }
    }

    public record Info(String nameKey, int color) {
    }

    public record Entry(int serialId, Info info, ContextualStackProvider provider) {
    }

    private static final Map<Integer, Info> INFO = new HashMap<>();
    private static final List<Entry> ENTRIES = new ArrayList<>();

    private StackDisplayRegistry() {
    }

    public static void register(int serialId, Info info, StackProvider provider) {
        register(serialId, info, (player, ctx) -> provider.getStacks(player));
    }

    public static void register(int serialId, Info info, ContextualStackProvider provider) {
        if (INFO.containsKey(serialId)) {
            throw new IllegalArgumentException("叠层显示 serialId 重复: " + serialId);
        }
        INFO.put(serialId, info);
        ENTRIES.add(new Entry(serialId, info, provider));
    }

    public static List<Entry> getEntries() {
        return ENTRIES;
    }

    public static Info getInfo(int serialId) {
        return INFO.get(serialId);
    }
}
