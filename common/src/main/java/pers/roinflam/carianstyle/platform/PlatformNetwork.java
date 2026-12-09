package pers.roinflam.carianstyle.platform;

import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;


// 别的模组用 ServerPlayer 加假连接做的机器人也在玩家列表里，没协商过本模组频道的不该收，所以发之前先问 canSend。
// 1.20.1 没有原版的自定义包接口，广播时共用的原版包只能由平台建（各加载器的通道名、包头不一样）。
public interface PlatformNetwork {

    boolean canSend(ServerPlayer player, Class<?> packetType);

    // 不检查 canSend，调用方先问
    void send(ServerPlayer player, Object packet);

    // 可以原样发给多个玩家；不检查 canSend
    Packet<?> toVanillaPacket(Object packet);
}
