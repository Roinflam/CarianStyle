package pers.roinflam.carianstyle.event;

import net.minecraft.server.MinecraftServer;
import pers.roinflam.carianstyle.bus.Event;

public abstract class ServerTickEvent extends Event {

    public abstract MinecraftServer getServer();

    // NeoForge 1.21.1 在 tick 计数自增之后、速率管理器之前，Fabric 1.21.1 晚过速率管理器；
    // Forge 1.20.1 在自增之前、Fabric 1.20.1 在自增之后，读 getTickCount() 会差 1，现有监听都不读
    public abstract static class Pre extends ServerTickEvent {
    }

    public abstract static class Post extends ServerTickEvent {
    }
}
