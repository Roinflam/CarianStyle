package pers.roinflam.carianstyle.event.impl;

import net.minecraft.server.MinecraftServer;
import pers.roinflam.carianstyle.event.ServerStartedEvent;

public final class ServerStartedEventImpl extends ServerStartedEvent {

    private final MinecraftServer server;

    public ServerStartedEventImpl(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public MinecraftServer getServer() {
        return server;
    }
}
