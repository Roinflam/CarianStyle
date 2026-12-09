package pers.roinflam.carianstyle.event;

import net.minecraft.world.entity.Entity;
import pers.roinflam.carianstyle.bus.Event;

public abstract class EntityEvent extends Event {

    public abstract Entity getEntity();
}
