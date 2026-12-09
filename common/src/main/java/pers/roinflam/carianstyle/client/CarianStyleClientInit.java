package pers.roinflam.carianstyle.client;

import pers.roinflam.carianstyle.config.ClientVisualConfig;
import pers.roinflam.carianstyle.platform.ClientPlatform;
import pers.roinflam.carianstyle.visual.client.CarianStyleAuraDisplays;
import pers.roinflam.carianstyle.visual.client.VisualRangeCheck;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import javax.annotation.Nonnull;

// 要在主线程上调。按键和 HUD 层要的登记时机更早，不在这里，由入口经 ClientContent 交出去。
public final class CarianStyleClientInit {

    private static boolean done;

    private CarianStyleClientInit() {
    }

    public static void setup(@Nonnull ClientPlatform platform) {
        if (done) {
            throw new IllegalStateException("客户端初始化已经做过了");
        }
        done = true;

        // 客户端启动即加载，避免必须先打开百科才能应用特效开关。
        ClientVisualConfig.load();
        VisualToggle.ensureLoaded();

        ClientContent.registerEntityRenderers(platform);
        ClientContent.registerBlockRenderLayers(platform);

        CarianStyleAuraDisplays.init();

        // 只读常量、记日志：查各渲染器的裁剪距离没超过数据来源的范围上限，
        // 免得改了某个 CULL 之后远处的特效悄悄消失。
        VisualRangeCheck.validate();
    }
}
