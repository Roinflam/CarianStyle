package pers.roinflam.carianstyle.client;

import net.minecraft.client.renderer.RenderType;
import pers.roinflam.carianstyle.entity.render.GlintbladesRender;
import pers.roinflam.carianstyle.init.CarianStyleBlocks;
import pers.roinflam.carianstyle.init.CarianStyleEntity;
import pers.roinflam.carianstyle.init.CarianStyleItem;
import pers.roinflam.carianstyle.platform.ClientPlatform;
import pers.roinflam.carianstyle.visual.client.StackHudRegister;

import javax.annotation.Nonnull;

public final class ClientContent {

    private ClientContent() {
    }

    public static void registerKeyMappings(@Nonnull ClientPlatform platform) {
        CarianStyleKeys.register(platform);
    }

    public static void registerHudLayers(@Nonnull ClientPlatform platform) {
        StackHudRegister.register(platform);
    }

    public static void registerEntityRenderers(@Nonnull ClientPlatform platform) {
        platform.registerEntityRenderer(
                CarianStyleEntity.GLINTBLADES.get(),
                context -> new GlintbladesRender(context, CarianStyleItem.GLINTBLADES.get())
        );
    }

    public static void registerBlockRenderLayers(@Nonnull ClientPlatform platform) {
        platform.setBlockRenderLayer(CarianStyleBlocks.WHITE_FLAME.get(), RenderType.cutout());
        platform.setBlockRenderLayer(CarianStyleBlocks.YELLOW_FLAME.get(), RenderType.cutout());
        platform.setBlockRenderLayer(CarianStyleBlocks.CRIMSON_FLAME.get(), RenderType.cutout());
    }
}
