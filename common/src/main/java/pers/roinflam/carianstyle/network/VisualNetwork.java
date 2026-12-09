package pers.roinflam.carianstyle.network;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

// 单独一条 carianstyle:visual 通道，不动主通道。
// 三个包都是纯 S2C，登记时要声明方向：不声明的话任意客户端都能反向发包，让服务端去跑 StackHudManager 这些只该在客户端跑的逻辑。
public final class VisualNetwork {

    private VisualNetwork() {
    }

    public static void sendToPlayer(ServerPlayer player, StackDisplayPacket packet) {
        PayloadSend.toPlayer(player, packet);
    }

    public static void sendToNearby(ServerLevel level, double x, double y, double z,
                                    double range, AoeEffectPacket packet) {
        PayloadSend.toNear(level, x, y, z, range, packet);
    }

    // AOE 和战技分开重载、不泛化：编译期就分清两条特效链路，免得发到错的处理器上
    public static void sendToNearby(ServerLevel level, double x, double y, double z,
                                    double range, CombatArtEffectPacket packet) {
        PayloadSend.toNear(level, x, y, z, range, packet);
    }
}
