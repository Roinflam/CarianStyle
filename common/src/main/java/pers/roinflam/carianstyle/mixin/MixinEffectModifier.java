package pers.roinflam.carianstyle.mixin;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import pers.roinflam.carianstyle.handler.EffectModifierHandler;

// 同一个效果可能两次经过这里：CraftBukkit 系服务端药水 tick 期间 addEffect 只入队、末尾重放，处理器只在重放那次改
// 别改成往入队 / 重放代码里注入：那段是 CraftBukkit 加的，原版 Forge 找不到注入点，defaultRequire = 1 下单机会崩
@Mixin(LivingEntity.class)
public class MixinEffectModifier {

    @ModifyVariable(
            method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
            at = @At("HEAD"),
            argsOnly = true
    )
    private MobEffectInstance carianstyle$modifyEffect(MobEffectInstance effectInstance) {
        return EffectModifierHandler.handleEffectModification(
                (LivingEntity) (Object) this,
                effectInstance
        );
    }
}