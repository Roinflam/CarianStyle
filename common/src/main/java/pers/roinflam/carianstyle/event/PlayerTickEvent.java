package pers.roinflam.carianstyle.event;

public abstract class PlayerTickEvent extends PlayerEvent {

    // Player#tick 第一行发，两端都发
    public abstract static class Pre extends PlayerTickEvent {
    }
}
