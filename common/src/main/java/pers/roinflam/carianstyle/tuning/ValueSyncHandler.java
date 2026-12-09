package pers.roinflam.carianstyle.tuning;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.carianstyle.event.client.ClientPlayerNetworkEvent;
import pers.roinflam.carianstyle.event.PlayerEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.network.EnchantmentValuesPacket;
import pers.roinflam.carianstyle.network.PayloadSend;
import pers.roinflam.carianstyle.utils.util.LogUtil;

import javax.annotation.Nonnull;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 数值只在管理员手动重载时才变，登录时发一次就够，改完配置后用 broadcast 重发。
// 客户端断开时一定要清掉覆盖值：退回单人游戏还留着的话，渲染按服务器的值画、单人服务端按本地配置判定。
// 用 LoggingOut 不用换维度这类事件：只有真断开连接，本地值才重新是权威。
@EventBusSubscriber
public final class ValueSyncHandler {

    private ValueSyncHandler() {
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(@Nonnull PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        sendTo(player);
    }

    public static void sendTo(@Nonnull ServerPlayer player) {
        if (EnchantmentValues.sharedHandles().isEmpty()) {
            return;
        }
        PayloadSend.toPlayer(player, EnchantmentValuesPacket.ofCurrent());
    }

    public static void broadcast(@Nonnull MinecraftServer server) {
        if (EnchantmentValues.sharedHandles().isEmpty()) {
            return;
        }
        PayloadSend.toAll(server, EnchantmentValuesPacket.ofCurrent());
        LogUtil.info("卡利亚式附魔 - 已向 %d 名在线玩家重发共享数值",
                server.getPlayerList().getPlayerCount());
    }

    @EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
    public static final class ClientSide {

        private ClientSide() {
        }

        @SubscribeEvent
        public static void onLoggingOut(@Nonnull ClientPlayerNetworkEvent.LoggingOut event) {
            EnchantmentValues.clearSynced();
        }
    }
}
