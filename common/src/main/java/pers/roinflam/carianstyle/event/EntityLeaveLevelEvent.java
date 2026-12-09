package pers.roinflam.carianstyle.event;

import net.minecraft.world.level.Level;

// Fabric 侧只在服务端发，同 EntityJoinLevelEvent
public abstract class EntityLeaveLevelEvent extends EntityEvent {

    public abstract Level getLevel();
}
