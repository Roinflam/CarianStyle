package pers.roinflam.carianstyle.event;

import net.minecraft.world.level.Level;

// Fabric 侧只在服务端发（现有监听都判了端），以后有客户端监听要另补 ClientLevel 的发出点
// 不声明取消：本模组不取消它；别的模组取消之后，本模组后面的监听照样跳过
public abstract class EntityJoinLevelEvent extends EntityEvent {

    public abstract Level getLevel();

    public abstract boolean loadedFromDisk();
}
