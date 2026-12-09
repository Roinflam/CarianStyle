package pers.roinflam.carianstyle.event;

import net.minecraft.world.damagesource.DamageSource;
import pers.roinflam.carianstyle.bus.ICancellableEvent;

// die 第一行发，取消即不死；和 NeoForge 一样，不是服务端玩家的 Player 会经 Player#die 和 LivingEntity#die 各发一次
public abstract class LivingDeathEvent extends LivingEvent implements ICancellableEvent {

    public abstract DamageSource getSource();
}
