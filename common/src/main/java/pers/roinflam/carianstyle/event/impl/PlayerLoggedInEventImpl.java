package pers.roinflam.carianstyle.event.impl;

import net.minecraft.world.entity.player.Player;
import pers.roinflam.carianstyle.event.PlayerEvent;

public final class PlayerLoggedInEventImpl extends PlayerEvent.PlayerLoggedInEvent {

    private final Player entity;

    public PlayerLoggedInEventImpl(Player entity) {
        this.entity = entity;
    }

    @Override
    public Player getEntity() {
        return entity;
    }
}
