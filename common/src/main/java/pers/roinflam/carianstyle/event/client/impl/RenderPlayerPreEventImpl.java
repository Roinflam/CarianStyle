package pers.roinflam.carianstyle.event.client.impl;

import net.minecraft.world.entity.player.Player;
import pers.roinflam.carianstyle.event.client.RenderPlayerEvent;

public final class RenderPlayerPreEventImpl extends RenderPlayerEvent.Pre {

    private final Player entity;

    public RenderPlayerPreEventImpl(Player entity) {
        this.entity = entity;
    }

    @Override
    public Player getEntity() {
        return entity;
    }
}
