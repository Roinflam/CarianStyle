package pers.roinflam.carianstyle.visual.client;

import net.minecraft.resources.ResourceLocation;
import pers.roinflam.carianstyle.platform.ClientPlatform;
import pers.roinflam.carianstyle.utils.Reference;

import javax.annotation.Nonnull;

public final class StackHudRegister {

    // Forge 上覆盖层名一直是 carianstyle:carianstyle_stack_hud，别的模组排层次时可能按这个名字认，别改
    private static final ResourceLocation LAYER_ID = new ResourceLocation(Reference.MOD_ID, "carianstyle_stack_hud");

    private StackHudRegister() {
    }

    public static void register(@Nonnull ClientPlatform platform) {
        platform.registerHudAboveAll(LAYER_ID, StackHudOverlay.INSTANCE);
    }
}
