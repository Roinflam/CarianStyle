package pers.roinflam.carianstyle.network;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.carianstyle.visual.client.AoeEffectManager;


// 类型用 writeByte 写，新类型只能在末尾追加，插队会让新旧端把后面的类型全读错。
// durationMs 为 AUTO_DURATION 时客户端按类型用默认时长；满月这种时长看装备的，由服务端填实际毫秒数。
// entityId 为 -1 时特效定在发包坐标，>= 0 时跟着该实体走。
// decode 里卡 radius、durationMs、type 的范围：NaN、无穷或巨大值会画出整屏乱纹，或者常驻占着绘制预算。
public class AoeEffectPacket {

    // 要和客户端 AoeEffectManager / AoeEffectRenderer 的分发一一对应
    public static final int TYPE_CAUSALITY = 0;
    public static final int TYPE_FROST_QUAKE = 1;
    public static final int TYPE_REPULSION = 2;
    public static final int TYPE_SCARLET_BLOOM = 3;
    public static final int TYPE_FRENZIED_FLAME = 4;
    // 兼容层匹配不到专属类型时用
    public static final int TYPE_GENERIC = 5;
    public static final int TYPE_RED_LIGHTNING = 6;
    public static final int TYPE_MOON_BLESSING = 7;
    public static final int TYPE_SACRED_PURGE = 8;

    public static final int NO_ENTITY = -1;

    public static final int AUTO_DURATION = -1;

    // 比现有最大类型留了余量，以后追加类型不用跟着改这里
    private static final int MAX_TYPE = 63;

    // 最大的演出也就十几格，客户端渲染裁剪距离才 48 格
    private static final float MAX_RADIUS = 64.0F;

    // 最长的是满月回血 20 秒，留三倍余量
    private static final int MAX_DURATION_MS = 60_000;

    private final int type;
    private final double x;
    private final double y;
    private final double z;
    private final float radius;
    private final int entityId;
    private final int durationMs;

    public AoeEffectPacket(int type, double x, double y, double z, float radius) {
        this(type, x, y, z, radius, NO_ENTITY, AUTO_DURATION);
    }

    public AoeEffectPacket(int type, double x, double y, double z, float radius, int entityId) {
        this(type, x, y, z, radius, entityId, AUTO_DURATION);
    }

    public AoeEffectPacket(int type, double x, double y, double z, float radius,
                           int entityId, int durationMs) {
        this.type = type;
        this.x = x;
        this.y = y;
        this.z = z;
        this.radius = radius;
        this.entityId = entityId;
        this.durationMs = durationMs;
    }

    public int getType() {
        return type;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public double getZ() {
        return z;
    }

    public float getRadius() {
        return radius;
    }

    public int getEntityId() {
        return entityId;
    }

    public int getDurationMs() {
        return durationMs;
    }

    // entityId、durationMs 的哨兵都是 -1，负数走 VarInt 恒占 5 字节，不如定长 writeInt
    public static void encode(AoeEffectPacket packet, FriendlyByteBuf buf) {
        buf.writeByte(packet.type);
        buf.writeDouble(packet.x);
        buf.writeDouble(packet.y);
        buf.writeDouble(packet.z);
        buf.writeFloat(packet.radius);
        buf.writeInt(packet.entityId);
        buf.writeInt(packet.durationMs);
    }

    public static AoeEffectPacket decode(FriendlyByteBuf buf) {
        int type = buf.readByte();
        if (type < 0 || type > MAX_TYPE) {
            throw new IllegalArgumentException("AoeEffectPacket 的效果类型非法：" + type);
        }

        double x = PacketGuard.sanitizeCoordinate(buf.readDouble());
        double y = PacketGuard.sanitizeCoordinate(buf.readDouble());
        double z = PacketGuard.sanitizeCoordinate(buf.readDouble());

        // NaN / 无穷时回退到 1 格：画个小的，比不画容易发现
        float radius = PacketGuard.sanitize(buf.readFloat(), 0.0F, MAX_RADIUS, 1.0F);

        // 负数都归成 NO_ENTITY，免得 -7 这种被当成实体 id 去查
        int entityId = buf.readInt();
        if (entityId < 0) {
            entityId = NO_ENTITY;
        }

        int durationMs = buf.readInt();
        durationMs = durationMs < 0 ? AUTO_DURATION : PacketGuard.clamp(durationMs, 0, MAX_DURATION_MS);

        return new AoeEffectPacket(type, x, y, z, radius, entityId, durationMs);
    }

    // AoeEffectManager.spawn 不引用客户端专有的渲染类，两端都能加载，不用 DistExecutor 包。
    // 包登记为 PLAY_TO_CLIENT，服务端收到反向包在分发入口就拒了。
    public static void handle(AoeEffectPacket packet) {
        AoeEffectManager.spawn(packet.type, packet.x, packet.y, packet.z,
                packet.radius, packet.entityId, packet.durationMs);
    }
}
