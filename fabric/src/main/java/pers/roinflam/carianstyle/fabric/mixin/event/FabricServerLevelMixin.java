package pers.roinflam.carianstyle.fabric.mixin.event;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pers.roinflam.carianstyle.bus.CarianBus;
import pers.roinflam.carianstyle.event.impl.EntityJoinLevelEventImpl;

// addPlayer 后面还会走到 PersistentEntitySectionManager.addEntity，那边跳过服务端玩家，不会发两次。
// 不用 ENTITY_LOAD：它在加入之后、也给不出 loadedFromDisk。现有的加入世界监听都判了端，以后有客户端监听再补 ClientLevel 那两处。
@Mixin(ServerLevel.class)
public abstract class FabricServerLevelMixin {

    @Inject(method = "addPlayer", at = @At("HEAD"))
    private void carianstyle$playerJoinLevel(ServerPlayer player, CallbackInfo ci) {
        CarianBus.post(new EntityJoinLevelEventImpl(player, (ServerLevel) (Object) this, false));
    }
}
