package pers.roinflam.carianstyle.network;

import net.minecraft.network.FriendlyByteBuf;

import javax.annotation.Nonnull;

// 在解码时挡：两端版本不一致、包错位时，无关字节会被当成长度读出来，按它分配容器当场 OOM；放过去后面每个使用点都得各防一遍。
// 校验失败直接抛异常：SimpleChannel 捕获后断开那一端；返回个安全的空包只会把问题吞掉，日后查不到线索。
public final class PacketGuard {

    private PacketGuard() {
    }

    public static int checkSize(@Nonnull FriendlyByteBuf buf, int size, int maxSize,
                                int bytesPerElement, @Nonnull String packetName) {
        if (size < 0 || size > maxSize) {
            throw new IllegalArgumentException(
                    packetName + " 的元素个数非法：" + size + "（允许范围 0 ~ " + maxSize + "）");
        }
        long required = (long) size * bytesPerElement;
        if (required > buf.readableBytes()) {
            throw new IllegalArgumentException(
                    packetName + " 声称有 " + size + " 个元素（需 " + required
                            + " 字节），但缓冲区只剩 " + buf.readableBytes() + " 字节");
        }
        return size;
    }

    public static int readBoundedSize(@Nonnull FriendlyByteBuf buf, int maxSize,
                                      int bytesPerElement, @Nonnull String packetName) {
        return checkSize(buf, buf.readInt(), maxSize, bytesPerElement, packetName);
    }

    public static int readBoundedVarIntSize(@Nonnull FriendlyByteBuf buf, int maxSize,
                                            int bytesPerElement, @Nonnull String packetName) {
        return checkSize(buf, buf.readVarInt(), maxSize, bytesPerElement, packetName);
    }

    // NaN 半径渲染不会崩，但会画出整屏乱纹或者不画，很难查到是包里的一个浮点数
    public static float sanitize(float value, float min, float max, float fallback) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return fallback;
        }
        return Math.min(max, Math.max(min, value));
    }

    // 原版世界边界 ±3000 万格，留点余量；超出的只可能是包错位
    public static double sanitizeCoordinate(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0D;
        }
        return Math.min(32_000_000.0D, Math.max(-32_000_000.0D, value));
    }

    public static int clamp(int value, int min, int max) {
        return Math.min(max, Math.max(min, value));
    }
}
