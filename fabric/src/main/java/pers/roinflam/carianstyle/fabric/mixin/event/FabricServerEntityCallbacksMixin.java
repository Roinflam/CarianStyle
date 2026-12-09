package pers.roinflam.carianstyle.fabric.mixin.event;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pers.roinflam.carianstyle.bus.CarianBus;
import pers.roinflam.carianstyle.event.impl.EntityLeaveLevelEventImpl;

// 发在 onTrackingEnd 末尾，同 Forge；不用 Fabric API 的 ENTITY_UNLOAD，它在方法开头。
// 外层 ServerLevel 的引用是编译器生成的合成字段，Mojmap 不给它起名，开发和生产环境都叫中间名 field_26936。
@Mixin(targets = "net.minecraft.server.level.ServerLevel$EntityCallbacks")
public abstract class FabricServerEntityCallbacksMixin {

    @SuppressWarnings("ShadowTarget")
    @Shadow
    @Final
    ServerLevel field_26936;

    @Inject(method = "onTrackingEnd(Lnet/minecraft/world/entity/Entity;)V", at = @At("TAIL"))
    private void carianstyle$entityLeaveLevel(Entity entity, CallbackInfo ci) {
        CarianBus.post(new EntityLeaveLevelEventImpl(entity, field_26936));
    }
}
