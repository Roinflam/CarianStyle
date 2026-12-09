package pers.roinflam.carianstyle.visual.client;

import net.minecraft.client.Minecraft;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.event.client.ClientTickEvent;

// 判断在不在世界要用 Minecraft，CombatArtEffectManager 自己不能碰客户端专有的类，所以拆到这里
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class CombatArtEffectClientTicker {

    private CombatArtEffectClientTicker() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        CombatArtEffectManager.tick(Minecraft.getInstance().level != null);
    }
}
