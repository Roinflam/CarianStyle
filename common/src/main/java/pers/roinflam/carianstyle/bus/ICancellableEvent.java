package pers.roinflam.carianstyle.bus;

// 默认实现把状态记在 Event 的字段上；NeoForge / Forge 的直通包装覆写这两个方法，读写平台事件本身的取消状态，
// 这样本模组和别的模组在同一个平台事件上取消、撤销取消，彼此都看得见。只能由 Event 的子类实现。
public interface ICancellableEvent {

    default boolean isCanceled() {
        return ((Event) this).canceled;
    }

    default void setCanceled(boolean canceled) {
        ((Event) this).canceled = canceled;
    }
}
