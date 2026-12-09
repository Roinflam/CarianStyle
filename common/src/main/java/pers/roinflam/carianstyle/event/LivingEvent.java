package pers.roinflam.carianstyle.event;

import net.minecraft.world.entity.LivingEntity;

public abstract class LivingEvent extends EntityEvent {

    @Override
    public abstract LivingEntity getEntity();
}
