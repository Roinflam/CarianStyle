package pers.roinflam.carianstyle.annotation;

import pers.roinflam.carianstyle.bus.EventPriority;

public enum EnchantmentEventPriority {
    HIGHEST(EventPriority.HIGHEST),

    HIGH(EventPriority.HIGH),

    NORMAL(EventPriority.NORMAL),

    LOW(EventPriority.LOW),

    LOWEST(EventPriority.LOWEST);

    private final EventPriority forgeEventPriority;

    EnchantmentEventPriority(EventPriority forgeEventPriority) {
        this.forgeEventPriority = forgeEventPriority;
    }

    public EventPriority getForgeEventPriority() {
        return forgeEventPriority;
    }

    public static EnchantmentEventPriority fromForgeEventPriority(EventPriority forgeEventPriority) {
        for (EnchantmentEventPriority priority : values()) {
            if (priority.forgeEventPriority == forgeEventPriority) {
                return priority;
            }
        }
        return NORMAL;
    }
}