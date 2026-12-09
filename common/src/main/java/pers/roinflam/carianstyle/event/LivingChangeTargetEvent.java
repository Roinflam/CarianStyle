package pers.roinflam.carianstyle.event;

import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.bus.ICancellableEvent;

// Mob#setTarget、大脑写攻击目标记忆之前发，取消即保持原目标
public abstract class LivingChangeTargetEvent extends LivingEvent implements ICancellableEvent {

    public abstract LivingEntity getNewAboutToBeSetTarget();
}
