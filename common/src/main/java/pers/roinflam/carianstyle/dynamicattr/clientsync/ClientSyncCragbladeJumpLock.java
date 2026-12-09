package pers.roinflam.carianstyle.dynamicattr.clientsync;

import net.minecraft.client.Minecraft;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;
import pers.roinflam.carianstyle.utils.util.EntityLivingUtil;

import javax.annotation.Nonnull;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.PlayerTickEvent;

// 跳跃是客户端 aiStep 发起的，服务端设跳跃冷却拦不住，要在玩家 tick 开头、aiStep 之前把本地玩家的跳跃冷却顶住
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class ClientSyncCragbladeJumpLock {

    public static final int CRAGBLADE_SERIAL = 20;

    private ClientSyncCragbladeJumpLock() {
    }

    @SubscribeEvent
    public static void onPlayerTick(@Nonnull PlayerTickEvent.Pre event) {
        if (event.getEntity() != Minecraft.getInstance().player) {
            return;
        }
        if (ClientSyncEffectManager.shouldRenderEffect(CRAGBLADE_SERIAL, event.getEntity().getId())) {
            EntityLivingUtil.setJumped(event.getEntity());
        }
    }
}
