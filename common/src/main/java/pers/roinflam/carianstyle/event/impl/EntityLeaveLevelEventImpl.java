package pers.roinflam.carianstyle.event.impl;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import pers.roinflam.carianstyle.event.EntityLeaveLevelEvent;

public final class EntityLeaveLevelEventImpl extends EntityLeaveLevelEvent {

    private final Entity entity;
    private final Level level;

    public EntityLeaveLevelEventImpl(Entity entity, Level level) {
        this.entity = entity;
        this.level = level;
    }

    @Override
    public Entity getEntity() {
        return entity;
    }

    @Override
    public Level getLevel() {
        return level;
    }
}
