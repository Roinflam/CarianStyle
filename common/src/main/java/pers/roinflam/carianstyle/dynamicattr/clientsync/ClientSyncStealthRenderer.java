package pers.roinflam.carianstyle.dynamicattr.clientsync;

import pers.roinflam.carianstyle.event.client.RenderPlayerEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;

import javax.annotation.Nonnull;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 要在客户端静态订阅：apply 只在服务端调，独立服务器上客户端从不注册实例处理器，单人共用 JVM 才碰巧好用。
// 取消 RenderPlayerEvent.Pre 跳过整个 PlayerRenderer.render；碰撞箱和影子归 MixinEntityRenderDispatcher，着火的火焰照样可见，同原版隐身。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class ClientSyncStealthRenderer {

    // 和 DynamicAttributes 里 ClientSyncAttribute.register 的序列号对应，MixinEntityRenderDispatcher 隐藏影子时也用它
    public static final int STEALTH_SERIAL = 4;

    private ClientSyncStealthRenderer() {
    }

    @SubscribeEvent
    public static void onRenderPlayer(@Nonnull RenderPlayerEvent.Pre event) {
        if (ClientSyncEffectManager.shouldRenderEffect(STEALTH_SERIAL, event.getEntity().getId())) {
            event.setCanceled(true);
        }
    }
}
