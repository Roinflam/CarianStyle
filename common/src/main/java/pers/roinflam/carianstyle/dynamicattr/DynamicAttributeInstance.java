package pers.roinflam.carianstyle.dynamicattr;


import javax.annotation.Nonnull;

public class DynamicAttributeInstance {
    private final DynamicAttribute attribute;
    private final int initialDuration;
    private int duration;
    private final int amplifier;
    private int tickCounter = 0;
    private int totalTicksTriggered = 0;

    public DynamicAttributeInstance(@Nonnull DynamicAttribute attribute, int duration, int amplifier) {
        this.attribute = attribute;
        this.initialDuration = duration;
        this.duration = duration;
        this.amplifier = Math.max(0, amplifier);
    }

    public boolean tick(int ticks) {
        duration -= ticks;
        tickCounter += ticks;
        return duration <= 0;
    }

    public boolean shouldTriggerTick() {
        int interval = attribute.getTickInterval();
        if (tickCounter >= interval) {
            tickCounter -= interval;
            totalTicksTriggered++;
            return true;
        }
        return false;
    }

    public int calculateTotalTicks() {
        return initialDuration / attribute.getTickInterval();
    }

    public void refresh(int newDuration) {
        this.duration = newDuration;
    }

    public boolean shouldOverride(DynamicAttributeInstance other) {
        return this.attribute.equals(other.attribute) &&
                (this.amplifier > other.amplifier ||
                        (this.amplifier == other.amplifier && this.duration > other.duration));
    }

    public DynamicAttribute getAttribute() {
        return attribute;
    }

    public int getInitialDuration() {
        return initialDuration;
    }

    public int getDuration() {
        return duration;
    }

    public int getAmplifier() {
        return amplifier;
    }

    public int getTotalTicksTriggered() {
        return totalTicksTriggered;
    }
}