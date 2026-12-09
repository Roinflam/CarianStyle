package pers.roinflam.carianstyle.event;

import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.bus.ICancellableEvent;

// LivingEntity.tick() 开头发，取消则整个 tick 跳过；子类覆写 tick 后调了 super.tick() 才会走到
// Fabric 上由 mixin 在 tick 头部发，两端都发
public class LivingTickEvent extends LivingEvent implements ICancellableEvent {

    private final LivingEntity entity;

    public LivingTickEvent(LivingEntity entity) {
        this.entity = entity;
    }

    @Override
    public LivingEntity getEntity() {
        return entity;
    }
}
