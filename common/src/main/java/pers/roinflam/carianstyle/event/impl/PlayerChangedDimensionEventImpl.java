package pers.roinflam.carianstyle.event.impl;

import net.minecraft.world.entity.player.Player;
import pers.roinflam.carianstyle.event.PlayerEvent;

public final class PlayerChangedDimensionEventImpl extends PlayerEvent.PlayerChangedDimensionEvent {

    private final Player entity;

    public PlayerChangedDimensionEventImpl(Player entity) {
        this.entity = entity;
    }

    @Override
    public Player getEntity() {
        return entity;
    }
}
