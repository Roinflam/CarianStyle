package pers.roinflam.carianstyle.fabric;

import fuzs.forgeconfigapiport.api.config.v2.ForgeConfigRegistry;
import fuzs.forgeconfigapiport.api.config.v2.ModConfigEvents;
import net.fabricmc.api.ModInitializer;
import net.minecraftforge.fml.config.ModConfig;
import pers.roinflam.carianstyle.CarianContent;
import pers.roinflam.carianstyle.CarianStyleCommon;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.bus.CarianBus;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.fabric.network.FabricNetwork;
import pers.roinflam.carianstyle.platform.Services;
import pers.roinflam.carianstyle.scan.CarianSubscribers;
import pers.roinflam.carianstyle.scan.SubscriberSide;
import pers.roinflam.carianstyle.utils.Reference;
import pers.roinflam.carianstyle.utils.util.LogUtil;

// 先后照 Forge 主类构造器。Fabric 当场注册，没有注册事件可等，内容和附魔必须在这里声明完。
// 没有通用设置阶段，CarianStyleCommon.setup 放在最后直接调（入口在主线程上逐个模组执行，不用排队）。
// 没有加载完成事件：专用服在入口末尾检查转发表；客户端要等客户端入口把客户端事件声明完，检查放在客户端入口末尾。
public final class CarianStyleFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        // 平台事件转发进本模组总线，要在任何本模组监听登记之前装好
        FabricLogicEvents.init();

        LogUtil.separator();
        LogUtil.info("卡利亚式附魔 - 开始加载模组");

        try {
            // 服务端的频道和登录握手；客户端收包和握手回包在客户端入口挂
            LogUtil.info("卡利亚式附魔 - 正在注册网络通信处理器");
            FabricNetwork.register();
            LogUtil.info("卡利亚式附魔 - 网络通信处理器注册成功");

            registerConfig();

            LogUtil.info("卡利亚式附魔 - 正在注册游戏内容");
            CarianContent.bootstrap();

            LogUtil.info("卡利亚式附魔 - 正在按清单注册附魔");
            EnchantmentRegistry.loadFromIndex();
            LogUtil.info("卡利亚式附魔 - 附魔注册完成");

            // 生物 tick、伤害三段由 mixin 发，其余由逻辑类转发，都在列表里
            CarianBus.provide(FabricLogicEvents.forwardedEvents().toArray(new Class<?>[0]));

            LogUtil.info("卡利亚式附魔 - 正在登记事件订阅类");
            int subscribers = CarianSubscribers.register(SubscriberSide.BOTH, CarianBus::register).size();
            if (Services.platform().isClient()) {
                subscribers += CarianSubscribers.register(SubscriberSide.CLIENT, CarianBus::register).size();
            }
            LogUtil.info("卡利亚式附魔 - 事件订阅类登记完成，共 %d 个", subscribers);

            CarianStyleCommon.setup();

            if (!Services.platform().isClient()) {
                CarianBus.verifyProvided();
            }

            LogUtil.separator();

        } catch (Exception e) {
            LogUtil.error("卡利亚式附魔 - 模组初始化发生错误", e);
            throw new RuntimeException("卡利亚式附魔加载失败", e);
        }
    }

    // 先挂加载 / 重载回调再登记：Forge Config API Port 在登记时当场读文件，回调挂晚了第一次加载就收不到。
    // 重载回调可能在文件监视线程上执行，ConfigLoader.onLoaded 本身按这个前提写。
    private static void registerConfig() {
        ModConfigEvents.loading(Reference.MOD_ID).register(config -> ConfigLoader.onLoaded());
        ModConfigEvents.reloading(Reference.MOD_ID).register(config -> ConfigLoader.onLoaded());
        ForgeConfigRegistry.INSTANCE.register(Reference.MOD_ID, ModConfig.Type.COMMON, ConfigLoader.COMMON_CONFIG,
                "carianstyle-common.toml");
    }
}
