package pers.roinflam.carianstyle.fabric.mixin.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import pers.roinflam.carianstyle.fabric.FabricClientEvents;

// Fabric API 没有对应回调。Forge 在 renderHandsWithItems 里主手、副手各自调 renderArmWithItem 之前各发一次，这里包住那两处调用，取消就不执行。
// 两次视角晃动的 mulPose 都在这两处之前，拿到的姿态栈和 Forge 事件里的一样。
@Mixin(ItemInHandRenderer.class)
public abstract class MixinItemInHandRendererHands {

    @WrapWithCondition(method = "renderHandsWithItems",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"),
            expect = 2)
    private boolean carianstyle$renderHand(ItemInHandRenderer self, AbstractClientPlayer player, float partialTick,
                                           float pitch, InteractionHand hand, float swingProgress, ItemStack stack,
                                           float equippedProgress, PoseStack poseStack,
                                           MultiBufferSource bufferSource, int packedLight) {
        return FabricClientEvents.renderHand(partialTick, poseStack, bufferSource);
    }
}
