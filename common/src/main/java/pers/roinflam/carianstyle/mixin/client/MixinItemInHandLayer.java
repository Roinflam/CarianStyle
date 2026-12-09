package pers.roinflam.carianstyle.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pers.roinflam.carianstyle.visual.client.ShieldWardRenderer;

// 第三人称手持物品没有事件，只能注入这里，才能在盾牌自己的局部空间画（在世界空间画会跟着视线转，不跟着盾）
// 注入点取 popPose 之前：push / pop 在方法体内配平，到 TAIL 时手臂变换已经弹掉，护鞘会贴在实体根部歪掉
// 锚点用 popPose 不用 renderStatic：()V 没参数，不会因映射差异对不上；不写 remap = false，Fabric 要换成 intermediary 名
// 不注入 HEAD：特效半透明，要画在盾牌之后。method 写完整描述符，配合 defaultRequire = 1 签名不对加载期就报错
@Mixin(ItemInHandLayer.class)
public abstract class MixinItemInHandLayer {

    // 「是否左手」要和原版传给 renderStatic 的 flag 一致，算错护鞘会左右翻转或贴错面
    @Inject(
            method = "renderArmWithItem(Lnet/minecraft/world/entity/LivingEntity;"
                    + "Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/item/ItemDisplayContext;"
                    + "Lnet/minecraft/world/entity/HumanoidArm;"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"
            )
    )
    private void carianstyle$renderShieldWard(LivingEntity entity, ItemStack stack,
                                              ItemDisplayContext displayContext, HumanoidArm arm,
                                              PoseStack poseStack, MultiBufferSource buffer,
                                              int combinedLight, CallbackInfo ci) {
        ShieldWardRenderer.renderOnItem(entity, stack, displayContext,
                arm == HumanoidArm.LEFT, poseStack, buffer);
    }
}
