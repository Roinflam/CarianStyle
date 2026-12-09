package pers.roinflam.carianstyle.visual.client;

import net.minecraft.client.Minecraft;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.event.client.ClientTickEvent;

// 要用 Minecraft 拿当前世界，所以单独放一个只在客户端登记的类；
// AoeEffectManager 不碰客户端专有类，网络包引用它时两端都能加载。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class AoeEffectClientTicker {

    private AoeEffectClientTicker() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        AoeEffectManager.tick(Minecraft.getInstance().level);
    }
}
