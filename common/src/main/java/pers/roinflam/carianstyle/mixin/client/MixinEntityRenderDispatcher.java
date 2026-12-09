package pers.roinflam.carianstyle.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pers.roinflam.carianstyle.dynamicattr.clientsync.ClientSyncStealthRenderer;
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;
import pers.roinflam.carianstyle.network.StealthHitboxSyncHelper;

// 本模组的隐身只取消 RenderPlayerEvent.Pre、不设原版隐身标志，原版画影子和碰撞箱只看那个标志，有人借 F3+B 碰撞箱看穿隐身
// 碰撞箱看 STEALTH_HITBOX_SERIAL，只在服务端开了 hideStealthHitbox 时下发；影子不受这个开关管，模型藏了影子还在是显示缺陷
// 目标是静态方法，注入处理器也要 static；方法名写 Mojmap，remapJar 时改成 SRG 名，jar 里没有 refmap 是正常的
// EntityRenderDispatcher 纯客户端，放在 client 列表，混合端的服务端不会去加载
@Mixin(EntityRenderDispatcher.class)
public class MixinEntityRenderDispatcher {

    @Inject(
            method = "renderHitbox(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/entity/Entity;F)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void carianstyle$hideStealthHitbox(PoseStack poseStack, VertexConsumer buffer,
                                                      Entity entity, float partialTicks, CallbackInfo ci) {
        if (ClientSyncEffectManager.shouldRenderEffect(
                StealthHitboxSyncHelper.STEALTH_HITBOX_SERIAL, entity.getId())) {
            ci.cancel();
        }
    }

    @Inject(
            method = "renderShadow(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/entity/Entity;FFLnet/minecraft/world/level/LevelReader;F)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void carianstyle$hideStealthShadow(PoseStack poseStack, MultiBufferSource buffer,
                                                      Entity entity, float strength, float partialTicks,
                                                      LevelReader level, float radius, CallbackInfo ci) {
        // 只管玩家：序列号 4 对带隐身的怪物也会下发，但怪物的模型并不隐藏，影子得留着
        if (entity instanceof Player && ClientSyncEffectManager.shouldRenderEffect(
                ClientSyncStealthRenderer.STEALTH_SERIAL, entity.getId())) {
            ci.cancel();
        }
    }
}
