package pers.roinflam.carianstyle.network;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

// enchantment_values.json 各端各一份；力场半径、战斗倒计时这种客户端也要读的数不下发，服主一改，画的圈和判定就对不上。
// 只发 EnchantmentValues.defineShared 声明的：要不要同步写在声明那一行，不会漏。
// 登录时发一次，数值只在手动重载时变；断开时清掉覆盖，回单人自动读本地文件。
// 值的范围由 applySynced 按本端的定义校验，不由对端决定。
public class EnchantmentValuesPacket {

    // 共享数值目前只有 2 项，256 是数量级的余量
    private static final int MAX_ENTRIES = 256;

    private static final int MAX_KEY_LENGTH = 128;

    // 键至少 1 字节长度前缀 + 1 字节内容，值 8 字节 double；取最小值，宁可放过偏小的坏包也不误杀正常包
    private static final int MIN_BYTES_PER_ENTRY = 10;

    private final Map<String, Double> values;

    public EnchantmentValuesPacket(Map<String, Double> values) {
        this.values = values;
    }

    public static EnchantmentValuesPacket ofCurrent() {
        List<EnchantmentValues.Handle> shared = EnchantmentValues.sharedHandles();
        Map<String, Double> map = new HashMap<>(Math.max(4, shared.size() * 2));
        for (EnchantmentValues.Handle handle : shared) {
            map.put(handle.getCompoundKey(), handle.get());
        }
        return new EnchantmentValuesPacket(map);
    }

    public static void encode(EnchantmentValuesPacket packet, FriendlyByteBuf buf) {
        buf.writeVarInt(packet.values.size());
        for (Map.Entry<String, Double> entry : packet.values.entrySet()) {
            buf.writeUtf(entry.getKey(), MAX_KEY_LENGTH);
            buf.writeDouble(entry.getValue());
        }
    }

    public static EnchantmentValuesPacket decode(FriendlyByteBuf buf) {
        int size = PacketGuard.readBoundedVarIntSize(buf, MAX_ENTRIES, MIN_BYTES_PER_ENTRY,
                "EnchantmentValuesPacket");
        Map<String, Double> map = new HashMap<>(Math.max(4, Math.min(MAX_ENTRIES * 2, size * 2)));
        for (int i = 0; i < size; i++) {
            String key = buf.readUtf(MAX_KEY_LENGTH);
            map.put(key, buf.readDouble());
        }
        return new EnchantmentValuesPacket(map);
    }

    // applySynced 不引用客户端专有类，两端都能加载，不用 DistExecutor 包
    public static void handle(EnchantmentValuesPacket packet) {
        EnchantmentValues.applySynced(packet.values);
    }
}
