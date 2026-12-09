package pers.roinflam.carianstyle.event.impl;

import net.minecraft.world.entity.player.Player;
import pers.roinflam.carianstyle.event.PlayerEvent;

public final class PlayerLoggedOutEventImpl extends PlayerEvent.PlayerLoggedOutEvent {

    private final Player entity;

    public PlayerLoggedOutEventImpl(Player entity) {
        this.entity = entity;
    }

    @Override
    public Player getEntity() {
        return entity;
    }
}
