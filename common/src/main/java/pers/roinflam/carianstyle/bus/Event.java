package pers.roinflam.carianstyle.bus;

// 事件类全是模组自己的，三个平台共用：NeoForge / Forge 直通包装平台事件，Fabric 是字段型实现。
// 包装平台事件的子类覆写 isCanceled / setCanceled，取消状态直接落在平台事件上。
public abstract class Event {

    /** {@link ICancellableEvent} 默认实现用的取消标记；同包可见，只给接口的默认方法读写。 */
    boolean canceled;

    protected Event() {
    }
}
