package pers.roinflam.carianstyle.fabric.mixin.event;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.StartAttacking;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pers.roinflam.carianstyle.bus.CarianBus;
import pers.roinflam.carianstyle.event.LivingChangeTargetEvent;
import pers.roinflam.carianstyle.event.impl.LivingChangeTargetEventImpl;

// 在 StartAttacking 写 ATTACK_TARGET 记忆之前发，同 Forge 在这里的补丁；猪灵兽、僵尸疣猪兽、监守者直接写记忆、不经这里，Forge 也一样不发。
// Mojmap 不给 lambda 起名，开发和生产环境里都叫中间名 method_47123。
// 这个 lambda 里 LivingEntity 类型的局部只有选中的目标一个（槽 9），Mob 是参数（槽 5）。
@Mixin(StartAttacking.class)
public abstract class FabricStartAttackingMixin {

    @Inject(method = "method_47123",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/ai/behavior/declarative/MemoryAccessor;set(Ljava/lang/Object;)V"),
            cancellable = true)
    private static void carianstyle$changeTarget(CallbackInfoReturnable<Boolean> cir,
                                                 @Local(argsOnly = true) Mob mob,
                                                 @Local LivingEntity target) {
        LivingChangeTargetEvent event = CarianBus.post(new LivingChangeTargetEventImpl(mob, target));
        if (event.isCanceled()) {
            cir.setReturnValue(false);
        }
    }
}
