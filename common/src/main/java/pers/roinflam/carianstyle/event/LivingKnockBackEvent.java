package pers.roinflam.carianstyle.event;

// knockback 第一行发，在击退抗性之前
public abstract class LivingKnockBackEvent extends LivingEvent {

    public abstract float getStrength();

    public abstract void setStrength(float strength);
}
