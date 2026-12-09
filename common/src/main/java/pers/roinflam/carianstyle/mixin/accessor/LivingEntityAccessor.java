package pers.roinflam.carianstyle.mixin.accessor;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

// 写 Mojang 名，构建时随 jar 静态重映射成各平台运行期名字（没有 refmap）；按 SRG 名反射在 Fabric 上会全部落空
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {

    @Accessor("noJumpDelay")
    int carianstyle$getNoJumpDelay();

    @Accessor("noJumpDelay")
    void carianstyle$setNoJumpDelay(int ticks);

    @Accessor("useItemRemaining")
    int carianstyle$getUseItemRemaining();

    @Accessor("useItemRemaining")
    void carianstyle$setUseItemRemaining(int ticks);

    @Accessor("DATA_HEALTH_ID")
    static EntityDataAccessor<Float> carianstyle$getDataHealthId() {
        throw new AssertionError();
    }

    @Invoker("updatingUsingItem")
    void carianstyle$updatingUsingItem();

    @Accessor("lastHurtByPlayer")
    void carianstyle$setLastHurtByPlayer(Player player);

    @Accessor("lastHurtByPlayerTime")
    void carianstyle$setLastHurtByPlayerTime(int ticks);
}
