package pers.roinflam.carianstyle.dynamicattr;

import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nonnull;

public class EffectContext {
    private final LivingEntity entity;
    private final DynamicAttributeInstance instance;
    private final int totalDuration;
    private final int remainingDuration;
    private final int elapsedDuration;
    private final int totalTicks;
    private final int elapsedTicks;

    public EffectContext(@Nonnull LivingEntity entity,
                         @Nonnull DynamicAttributeInstance instance,
                         int totalTicks,
                         int elapsedTicks) {
        this.entity = entity;
        this.instance = instance;
        this.totalDuration = instance.getInitialDuration();
        this.remainingDuration = instance.getDuration();
        this.elapsedDuration = totalDuration - remainingDuration;
        this.totalTicks = totalTicks;
        this.elapsedTicks = elapsedTicks;
    }

    @Nonnull
    public LivingEntity getEntity() {
        return entity;
    }

    @Nonnull
    public DynamicAttributeInstance getInstance() {
        return instance;
    }

    public int getAmplifier() {
        return instance.getAmplifier();
    }

    public int getTotalDuration() {
        return totalDuration;
    }

    public int getRemainingDuration() {
        return remainingDuration;
    }

    public int getElapsedDuration() {
        return elapsedDuration;
    }

    public int getTotalTicks() {
        return totalTicks;
    }

    public int getElapsedTicks() {
        return elapsedTicks;
    }

    public double getProgress() {
        if (totalDuration <= 0) return 1.0;
        return (double) elapsedDuration / totalDuration;
    }

    public double getRemainingProgress() {
        return 1.0 - getProgress();
    }

    public boolean isStartPhase() {
        return getProgress() < 0.2;
    }

    public boolean isEndPhase() {
        return getProgress() >= 0.8;
    }

    public boolean remainingLessThan(int ticks) {
        return remainingDuration < ticks;
    }

    public boolean elapsedMoreThan(int ticks) {
        return elapsedDuration > ticks;
    }
}