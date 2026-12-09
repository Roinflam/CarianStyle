// 类名、方法名照 NeoForge 1.21.1，监听迁过来只换 import；只声明现有监听用到的成员
// 只有死亡、治疗、换目标、破坏方块声明 ICancellableEvent；没声明的平台事件直通包装仍实现取消接口，别的模组取消后本模组后面的监听照样跳过
package pers.roinflam.carianstyle.event;
