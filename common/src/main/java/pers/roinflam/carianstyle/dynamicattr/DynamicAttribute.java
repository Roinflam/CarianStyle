package pers.roinflam.carianstyle.dynamicattr;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

// 要监听事件的效果写静态监听，查 DynamicAttributeManager 判断实体身上有没有这个效果
public class DynamicAttribute {
    private final String registryName;
    private final Map<Attribute, ModifierConfig> modifierConfigs = new HashMap<>();
    private EffectCallback onTickCallback;
    private int tickInterval = 20;

    private LifecycleCallback onAppliedCallback;
    private LifecycleCallback onRemovedCallback;

    public DynamicAttribute(@Nonnull String registryName) {
        if (registryName == null || registryName.trim().isEmpty()) {
            throw new IllegalArgumentException("注册名不能为空");
        }
        this.registryName = registryName;
    }

    // 实际值是 baseValue * (amplifier + 1)
    public DynamicAttribute addModifier(Attribute attribute, double baseValue, AttributeModifier.Operation operation) {
        modifierConfigs.put(attribute, new ModifierConfig(baseValue, operation, null));
        return this;
    }

    public DynamicAttribute addModifier(Attribute attribute, AttributeModifier.Operation operation,
                                        @Nonnull ValueCalculator calculator) {
        modifierConfigs.put(attribute, new ModifierConfig(0, operation, calculator));
        return this;
    }

    public DynamicAttribute onTick(@Nonnull EffectCallback callback) {
        this.onTickCallback = callback;
        return this;
    }

    public DynamicAttribute setTickInterval(int ticks) {
        this.tickInterval = Math.max(1, ticks);
        return this;
    }

    public DynamicAttribute onApplied(@Nonnull LifecycleCallback callback) {
        this.onAppliedCallback = callback;
        return this;
    }

    public DynamicAttribute onRemoved(@Nonnull LifecycleCallback callback) {
        this.onRemovedCallback = callback;
        return this;
    }

    public void triggerOnApplied(@Nonnull LivingEntity entity) {
        if (onAppliedCallback != null) {
            try {
                onAppliedCallback.accept(entity, this);
            } catch (Exception e) {
                System.err.println("属性应用回调异常: " + registryName);
                e.printStackTrace();
            }
        }
    }

    public void triggerOnRemoved(@Nonnull LivingEntity entity) {
        if (onRemovedCallback != null) {
            try {
                onRemovedCallback.accept(entity, this);
            } catch (Exception e) {
                System.err.println("属性移除回调异常: " + registryName);
                e.printStackTrace();
            }
        }
    }

    public DynamicAttributeInstance createInstance(int duration, int amplifier) {
        return new DynamicAttributeInstance(this, duration, amplifier);
    }

    public DynamicAttributeInstance createInstance(int duration) {
        return createInstance(duration, 0);
    }

    public String getRegistryName() {
        return registryName;
    }

    public Map<Attribute, ModifierConfig> getModifierConfigs() {
        return modifierConfigs;
    }

    public int getTickInterval() {
        return tickInterval;
    }

    @Nullable
    public EffectCallback getOnTickCallback() {
        return onTickCallback;
    }

    @FunctionalInterface
    public interface LifecycleCallback {
        void accept(LivingEntity entity, DynamicAttribute attribute);
    }

    public static class ModifierConfig {
        public final double baseValue;
        public final AttributeModifier.Operation operation;
        public final ValueCalculator calculator;

        public ModifierConfig(double baseValue, AttributeModifier.Operation operation,
                              @Nullable ValueCalculator calculator) {
            this.baseValue = baseValue;
            this.operation = operation;
            this.calculator = calculator;
        }

        public double calculate(int amplifier) {
            if (calculator != null) {
                return calculator.calculate(amplifier);
            }
            return baseValue * (amplifier + 1);
        }
    }

    @FunctionalInterface
    public interface ValueCalculator {
        double calculate(int amplifier);
    }

    @FunctionalInterface
    public interface EffectCallback {
        void accept(EffectContext context);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DynamicAttribute)) return false;
        return registryName.equals(((DynamicAttribute) o).registryName);
    }

    @Override
    public int hashCode() {
        return registryName.hashCode();
    }
}