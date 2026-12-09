package pers.roinflam.carianstyle.network;

import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import pers.roinflam.carianstyle.platform.Services;

import javax.annotation.Nonnull;

// 广播范围照 Forge PacketDistributor 里调的 PlayerList.broadcastAll / broadcast 自己遍历，逐个先判能不能收；原版包只建一次，多人共用，只编码一次。
// 真玩家握手时都协商过两个通道，收到的包不变；假人和没协商通道的假连接不收。
public final class PayloadSend {

    private PayloadSend() {
    }

    // 不是假人、连接还在、协商过包所在的通道
    public static boolean canReceive(@Nonnull ServerPlayer player, @Nonnull Object packet) {
        return Services.network().canSend(player, packet.getClass());
    }

    public static void toPlayer(@Nonnull ServerPlayer player, @Nonnull Object packet) {
        if (canReceive(player, packet)) {
            Services.network().send(player, packet);
        }
    }

    public static void toDimension(@Nonnull ServerLevel level, @Nonnull Object packet) {
        ResourceKey<Level> dimension = level.dimension();
        Packet<?> vanilla = null;
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (player.level().dimension() == dimension && canReceive(player, packet)) {
                if (vanilla == null) {
                    vanilla = Services.network().toVanillaPacket(packet);
                }
                player.connection.send(vanilla);
            }
        }
    }

    // 距离判断同 PlayerList.broadcast
    public static void toNear(@Nonnull ServerLevel level, double x, double y, double z, double radius,
                              @Nonnull Object packet) {
        ResourceKey<Level> dimension = level.dimension();
        double r2 = radius * radius;
        Packet<?> vanilla = null;
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (player.level().dimension() != dimension) {
                continue;
            }
            double dx = x - player.getX();
            double dy = y - player.getY();
            double dz = z - player.getZ();
            if (dx * dx + dy * dy + dz * dz < r2 && canReceive(player, packet)) {
                if (vanilla == null) {
                    vanilla = Services.network().toVanillaPacket(packet);
                }
                player.connection.send(vanilla);
            }
        }
    }

    // server 由调用方给，不去全局取；为 null 时不发
    public static void toAll(MinecraftServer server, @Nonnull Object packet) {
        if (server == null) {
            return;
        }
        Packet<?> vanilla = null;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (canReceive(player, packet)) {
                if (vanilla == null) {
                    vanilla = Services.network().toVanillaPacket(packet);
                }
                player.connection.send(vanilla);
            }
        }
    }
}
