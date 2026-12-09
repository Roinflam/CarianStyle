package pers.roinflam.carianstyle.event.impl;

import net.minecraft.server.MinecraftServer;
import pers.roinflam.carianstyle.event.ServerTickEvent;

public final class ServerTickPostEventImpl extends ServerTickEvent.Post {

    private final MinecraftServer server;

    public ServerTickPostEventImpl(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public MinecraftServer getServer() {
        return server;
    }
}
