package pers.roinflam.carianstyle.fabric.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pers.roinflam.carianstyle.fabric.FabricClientEvents;

// Forge 在 LivingEntityRenderer#render 最后一句发，原版方法只有一个 return，TAIL 就是同一位置；玩家渲染前被取消时父类不调，这里也不发，同 Forge。
// 方法按泛型擦除后的描述符写，避开参数是 Entity 的桥方法。
@Mixin(LivingEntityRenderer.class)
public abstract class MixinLivingEntityRendererPost {

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("TAIL"))
    private void carianstyle$renderPost(LivingEntity entity, float entityYaw, float partialTick,
                                        PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                                        CallbackInfo ci) {
        FabricClientEvents.renderLivingPost(entity, partialTick, poseStack, bufferSource);
    }
}
