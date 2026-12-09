package pers.roinflam.carianstyle.event.client;

import pers.roinflam.carianstyle.bus.Event;

public abstract class ClientTickEvent extends Event {

    // Minecraft#tick 最后发
    public abstract static class Post extends ClientTickEvent {
    }
}
