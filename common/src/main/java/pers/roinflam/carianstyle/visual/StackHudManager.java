package pers.roinflam.carianstyle.visual;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

// 放在通用包：两端共用的网络包 handle 会引用这里，本类不碰客户端专有 API，服务端加载也安全。
// 排序先分档：冷却倒计时、带进度条的叠层、只显示数字的常驻状态，同档按 serialId。
// StackHudOverlay 行数超出时折叠末尾几行，这样折掉的是常驻状态，不是正在倒数的冷却。
public final class StackHudManager {

    public record Entry(int serialId, int count, int max, boolean cooldown) {
    }

    private static int tierOf(Entry entry) {
        if (entry.cooldown()) {
            return 0;
        }
        return entry.max() > 0 ? 1 : 2;
    }

    private static final Comparator<Entry> ORDER =
            Comparator.comparingInt(StackHudManager::tierOf)
                    .thenComparingInt(Entry::serialId);

    private static volatile List<Entry> entries = Collections.emptyList();

    private StackHudManager() {
    }

    public static void accept(Map<Integer, StackDisplayRegistry.Stacks> stacks) {
        if (stacks.isEmpty()) {
            entries = Collections.emptyList();
            return;
        }
        List<Entry> list = new ArrayList<>(stacks.size());
        for (Map.Entry<Integer, StackDisplayRegistry.Stacks> e : stacks.entrySet()) {
            StackDisplayRegistry.Stacks s = e.getValue();
            list.add(new Entry(e.getKey(), s.count(), s.max(), s.cooldown()));
        }
        // 同档内还要按 serialId 排，不然顺序跟着 HashMap 遍历走，每次轮询 HUD 上的行都会换位
        list.sort(ORDER);
        entries = list;
    }

    public static List<Entry> getEntries() {
        return entries;
    }

    public static void clear() {
        entries = Collections.emptyList();
    }
}
