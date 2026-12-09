package pers.roinflam.carianstyle.event.impl;

import net.minecraft.server.MinecraftServer;
import pers.roinflam.carianstyle.event.ServerTickEvent;

public final class ServerTickPreEventImpl extends ServerTickEvent.Pre {

    private final MinecraftServer server;

    public ServerTickPreEventImpl(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public MinecraftServer getServer() {
        return server;
    }
}
