package pers.roinflam.carianstyle.event.impl;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import pers.roinflam.carianstyle.event.CriticalHitEvent;

// 倍率初值由发出点照平台给（原版暴击 1.5，否则 1.0），不要一律写 1.5
public final class CriticalHitEventImpl extends CriticalHitEvent {

    private final Player entity;
    private final Entity target;
    private float damageMultiplier;
    private final boolean vanillaCritical;

    public CriticalHitEventImpl(Player entity, Entity target, float damageMultiplier, boolean vanillaCritical) {
        this.entity = entity;
        this.target = target;
        this.damageMultiplier = damageMultiplier;
        this.vanillaCritical = vanillaCritical;
    }

    @Override
    public Player getEntity() {
        return entity;
    }

    @Override
    public Entity getTarget() {
        return target;
    }

    @Override
    public float getDamageMultiplier() {
        return damageMultiplier;
    }

    @Override
    public void setDamageMultiplier(float damageMultiplier) {
        this.damageMultiplier = damageMultiplier;
    }

    @Override
    public boolean isVanillaCritical() {
        return vanillaCritical;
    }

    // Fabric 侧的发出点用这个返回值写回原版的暴击布尔；本模组的监听不改是否暴击
    public boolean isCriticalHit() {
        return vanillaCritical;
    }
}
