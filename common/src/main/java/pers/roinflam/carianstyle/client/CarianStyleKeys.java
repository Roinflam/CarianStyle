package pers.roinflam.carianstyle.client;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import pers.roinflam.carianstyle.client.gui.CodexTheme;
import pers.roinflam.carianstyle.platform.ClientPlatform;
import pers.roinflam.carianstyle.utils.Reference;

import javax.annotation.Nonnull;
import pers.roinflam.carianstyle.event.client.ClientTickEvent;

// Forge 上按键带「只在游戏内生效」的冲突上下文，要到按键注册事件里才真正登记；响应在 Handler 里，每个客户端 tick 末尾查。
// 默认 K：原版和常见模组都没占（E 背包、R 合成、J / N 是 JEI、REI 一类，M 是地图类模组）。
public final class CarianStyleKeys {

    private static final String CATEGORY = "key.categories." + Reference.MOD_ID;

    private static final String OPEN_CODEX_NAME = "key." + Reference.MOD_ID + ".open_codex";

    private static KeyMapping openCodex;

    private CarianStyleKeys() {
    }

    public static void register(@Nonnull ClientPlatform platform) {
        if (openCodex != null) {
            throw new IllegalStateException("按键已经登记过了");
        }
        openCodex = platform.registerKeyMapping(OPEN_CODEX_NAME, GLFW.GLFW_KEY_K, CATEGORY);
    }

    public static KeyMapping openCodex() {
        return openCodex;
    }

    @pers.roinflam.carianstyle.bus.EventBusSubscriber(side = pers.roinflam.carianstyle.bus.EventBusSubscriber.Side.CLIENT)
    public static final class Handler {

        private Handler() {
        }

        @pers.roinflam.carianstyle.bus.SubscribeEvent
        public static void onClientTick(@Nonnull ClientTickEvent.Post event) {
            KeyMapping key = openCodex;
            if (key == null) {
                return;
            }

            Minecraft minecraft = Minecraft.getInstance();
            // 已有界面打开时不响应，避免在聊天框里按 K 就弹出百科
            if (minecraft.screen != null || minecraft.player == null) {
                // 仍需清空积压的点击，否则关掉界面后会立刻再弹一次
                while (key.consumeClick()) {
                }
                return;
            }

            boolean triggered = false;
            while (key.consumeClick()) {
                triggered = true;
            }

            if (triggered) {
                CodexTheme.openCurrent();
            }
        }
    }
}
