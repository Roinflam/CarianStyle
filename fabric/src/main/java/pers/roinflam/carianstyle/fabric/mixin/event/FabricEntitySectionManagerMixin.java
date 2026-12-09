package pers.roinflam.carianstyle.fabric.mixin.event;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pers.roinflam.carianstyle.bus.CarianBus;
import pers.roinflam.carianstyle.event.impl.EntityJoinLevelEventImpl;

// 新生成、读区块和世界生成都经这一处，第二参就是 loadedFromDisk。这个管理器只在服务端用。
// 服务端玩家跳过：ServerLevel.addPlayer 开头已经发过（FabricServerLevelMixin），接着又会走到这里。
@Mixin(PersistentEntitySectionManager.class)
public abstract class FabricEntitySectionManagerMixin<T extends EntityAccess> {

    @Inject(method = "addEntity", at = @At("HEAD"))
    private void carianstyle$entityJoinLevel(T access, boolean loadedFromDisk, CallbackInfoReturnable<Boolean> cir) {
        if (access instanceof Entity entity && !(entity instanceof ServerPlayer)) {
            CarianBus.post(new EntityJoinLevelEventImpl(entity, entity.level(), loadedFromDisk));
        }
    }
}
