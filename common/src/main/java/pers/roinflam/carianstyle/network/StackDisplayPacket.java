package pers.roinflam.carianstyle.network;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.carianstyle.visual.StackDisplayRegistry;
import pers.roinflam.carianstyle.visual.StackHudManager;

import java.util.HashMap;
import java.util.Map;

// 发全量快照：单个玩家的叠层种类就个位数，服务端已经做了差量判断；上限随包发，因为有的随等级变，客户端推不出来。
// 冷却项的 count / max 是剩余冷却刻和总冷却刻。
// 容量用 Math.min 兜着：size 在 2^29~2^30 之间时 size * 2 还是十亿级的正数，HashMap 会按它分配桶直接 OOM。
public class StackDisplayPacket {

    // 叠层项是静态注册的，个位数到几十个
    private static final int MAX_ENTRIES = 128;

    // 三个 VarInt 各至少 1 字节 + 1 字节 boolean；取最小值，宁可放过偏小的坏包也不误杀正常包
    private static final int MIN_BYTES_PER_ENTRY = 4;

    private final Map<Integer, StackDisplayRegistry.Stacks> stacks;

    public StackDisplayPacket(Map<Integer, StackDisplayRegistry.Stacks> stacks) {
        this.stacks = stacks;
    }

    public static void encode(StackDisplayPacket packet, FriendlyByteBuf buf) {
        buf.writeVarInt(packet.stacks.size());
        for (Map.Entry<Integer, StackDisplayRegistry.Stacks> e : packet.stacks.entrySet()) {
            StackDisplayRegistry.Stacks s = e.getValue();
            buf.writeVarInt(e.getKey());
            buf.writeVarInt(s.count());
            buf.writeVarInt(Math.max(0, s.max()));
            buf.writeBoolean(s.cooldown());
        }
    }

    public static StackDisplayPacket decode(FriendlyByteBuf buf) {
        int size = PacketGuard.readBoundedVarIntSize(buf, MAX_ENTRIES, MIN_BYTES_PER_ENTRY,
                "StackDisplayPacket");
        // size 已经卡在 MAX_ENTRIES 以内，min 是防以后调大 MAX_ENTRIES 又溢出
        int capacity = Math.max(4, Math.min(MAX_ENTRIES * 2, size * 2));
        Map<Integer, StackDisplayRegistry.Stacks> map = new HashMap<>(capacity);
        for (int i = 0; i < size; i++) {
            int serialId = buf.readVarInt();
            int count = buf.readVarInt();
            int max = buf.readVarInt();
            boolean cooldown = buf.readBoolean();
            map.put(serialId, new StackDisplayRegistry.Stacks(count, max, cooldown));
        }
        return new StackDisplayPacket(map);
    }

    public static void handle(StackDisplayPacket packet) {
        StackHudManager.accept(packet.stacks);
    }
}
