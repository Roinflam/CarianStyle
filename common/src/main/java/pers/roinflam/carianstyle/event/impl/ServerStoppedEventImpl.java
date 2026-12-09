package pers.roinflam.carianstyle.event.impl;

import net.minecraft.server.MinecraftServer;
import pers.roinflam.carianstyle.event.ServerStoppedEvent;

public final class ServerStoppedEventImpl extends ServerStoppedEvent {

    private final MinecraftServer server;

    public ServerStoppedEventImpl(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public MinecraftServer getServer() {
        return server;
    }
}
