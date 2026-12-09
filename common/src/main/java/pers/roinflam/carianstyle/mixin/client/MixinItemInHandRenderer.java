package pers.roinflam.carianstyle.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pers.roinflam.carianstyle.visual.client.ShieldWardRenderer;

// 不用 Forge 的 RenderHandEvent：它在手臂变换之前触发，PoseStack 还在相机空间，画出来会浮在屏幕正中。
// 注入在 popPose 之前而不是 TAIL：原方法自己配平了 push / pop，到 TAIL 时已经弹回相机空间。
// 锚点选 popPose 不选 renderItem：描述符是 ()V，不会因映射对不上；renderItem 还有两个调用点。
// 不写 remap = false：popPose 在 Forge 上要换 SRG 名、在 Fabric 上要换 intermediary 名。
@Mixin(ItemInHandRenderer.class)
public abstract class MixinItemInHandRenderer {

    // displayContext 和左右手照抄原版同一方法里的算法，算错了护膜会左右翻转或贴错面
    @Inject(
            method = "renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FF"
                    + "Lnet/minecraft/world/InteractionHand;F"
                    + "Lnet/minecraft/world/item/ItemStack;F"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"
            )
    )
    private void carianstyle$renderShieldWardFirstPerson(AbstractClientPlayer player,
                                                         float partialTicks, float pitch,
                                                         InteractionHand hand, float swingProgress,
                                                         ItemStack stack, float equippedProgress,
                                                         PoseStack poseStack, MultiBufferSource buffer,
                                                         int combinedLight, CallbackInfo ci) {
        HumanoidArm arm = (hand == InteractionHand.MAIN_HAND)
                ? player.getMainArm()
                : player.getMainArm().getOpposite();
        boolean rightArm = arm == HumanoidArm.RIGHT;
        ItemDisplayContext displayContext = rightArm
                ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
        ShieldWardRenderer.renderOnItem(player, stack, displayContext,
                !rightArm, poseStack, buffer);
    }
}
