package pers.roinflam.carianstyle.event.impl;

import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.event.LivingChangeTargetEvent;

public final class LivingChangeTargetEventImpl extends LivingChangeTargetEvent {

    private final LivingEntity entity;
    private final LivingEntity newAboutToBeSetTarget;

    public LivingChangeTargetEventImpl(LivingEntity entity, LivingEntity newAboutToBeSetTarget) {
        this.entity = entity;
        this.newAboutToBeSetTarget = newAboutToBeSetTarget;
    }

    @Override
    public LivingEntity getEntity() {
        return entity;
    }

    @Override
    public LivingEntity getNewAboutToBeSetTarget() {
        return newAboutToBeSetTarget;
    }
}
