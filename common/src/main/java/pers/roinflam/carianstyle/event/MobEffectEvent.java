package pers.roinflam.carianstyle.event;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

public abstract class MobEffectEvent extends LivingEvent {

    // 移除事件里可能为空：按类型移除而身上本来没有时
    public abstract MobEffectInstance getEffectInstance();

    // 已判定可以施加、写进身上之前发，新加和叠加都发；forceAddEffect 不发，同 NeoForge
    public abstract static class Added extends MobEffectEvent {

        @Override
        public abstract MobEffectInstance getEffectInstance();
    }

    // 按类型移除、全部清除都发；牛奶、图腾、蜂蜜都经过这里
    public abstract static class Remove extends MobEffectEvent {

        public abstract MobEffect getEffect();
    }

    // 到期、移除之前发，只在服务端
    public abstract static class Expired extends MobEffectEvent {

        @Override
        public abstract MobEffectInstance getEffectInstance();
    }
}
