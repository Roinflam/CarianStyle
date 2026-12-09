package pers.roinflam.carianstyle.bus;

// 和 NeoForge / Forge 的同名枚举按序号对应，转发层靠 ordinal() 换算，顺序不能动
public enum EventPriority {
    HIGHEST,
    HIGH,
    NORMAL,
    LOW,
    LOWEST
}
