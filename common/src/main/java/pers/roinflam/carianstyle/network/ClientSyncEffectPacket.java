package pers.roinflam.carianstyle.network;

import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;

// size 来自字节流：两端版本不一致、包错位时会读到巨大的随机数，直接 new ArrayList(size) 一进服就 OOM，堆栈还指不到原因。
// 所以长度走 PacketGuard.readBoundedSize，有硬上限、也拿剩余字节数交叉验证，越界抛异常断线，原因留在断线日志里。
public class ClientSyncEffectPacket {

    // 正常是个位数到几十，留了两个数量级的余量
    private static final int MAX_ENTITY_IDS = 4096;

    private static final int BYTES_PER_ID = 4;

    public enum Action {
        ADD(0),
        REMOVE(1),
        FULL_SYNC(2);

        final int id;

        Action(int id) {
            this.id = id;
        }

        static Action fromId(int id) {
            for (Action a : values()) if (a.id == id) return a;
            return FULL_SYNC;
        }
    }

    private final int serialNumber;
    private final Action action;
    private final List<Integer> entityIds;

    public ClientSyncEffectPacket(int serialNumber, Action action, List<Integer> entityIds) {
        this.serialNumber = serialNumber;
        this.action = action;
        this.entityIds = new ArrayList<>(entityIds);
    }

    public static ClientSyncEffectPacket delta(int serialNumber, Action action, int entityId) {
        return new ClientSyncEffectPacket(serialNumber, action, List.of(entityId));
    }

    public static ClientSyncEffectPacket fullSync(int serialNumber, List<Integer> entityIds) {
        return new ClientSyncEffectPacket(serialNumber, Action.FULL_SYNC, entityIds);
    }

    public static void encode(ClientSyncEffectPacket packet, FriendlyByteBuf buf) {
        buf.writeInt(packet.serialNumber);
        buf.writeByte(packet.action.id);
        buf.writeInt(packet.entityIds.size());
        for (Integer id : packet.entityIds) {
            buf.writeInt(id);
        }
    }

    public static ClientSyncEffectPacket decode(FriendlyByteBuf buf) {
        int serialNumber = buf.readInt();
        Action action = Action.fromId(buf.readByte());
        int size = PacketGuard.readBoundedSize(buf, MAX_ENTITY_IDS, BYTES_PER_ID,
                "ClientSyncEffectPacket");
        List<Integer> entityIds = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            entityIds.add(buf.readInt());
        }
        return new ClientSyncEffectPacket(serialNumber, action, entityIds);
    }

    public static void handle(ClientSyncEffectPacket packet) {
        ClientSyncEffectManager.handlePacket(packet.serialNumber, packet.action, packet.entityIds);
    }
}
