package pers.roinflam.carianstyle.event;

import net.minecraft.world.entity.Entity;

// 判定暴击之后、乘倍率之前发，倍率初值原版暴击 1.5、否则 1.0；附魔加成在乘倍率之后才加，同 NeoForge
public abstract class CriticalHitEvent extends PlayerEvent {

    public abstract Entity getTarget();

    public abstract boolean isVanillaCritical();

    public abstract float getDamageMultiplier();

    public abstract void setDamageMultiplier(float multiplier);
}
