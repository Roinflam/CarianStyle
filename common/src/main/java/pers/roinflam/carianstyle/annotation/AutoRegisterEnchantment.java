package pers.roinflam.carianstyle.annotation;

import pers.roinflam.carianstyle.bus.EventPriority;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface AutoRegisterEnchantment {

    String id();

    pers.roinflam.carianstyle.annotation.EnchantmentCategory category();

    EnchantmentRarity rarity();

    EnchantType type() default EnchantType.BREAKABLE;

    // 取值见 CarianStyleEnchantments 里的 SHIELD、ARMS、PICKAXE；不为空时忽略 type()
    String customType() default "";

    EnchantSlot[] slots() default {EnchantSlot.MAINHAND};

    Class<?>[] conflictsWith() default {};

    Class<?>[] allowWith() default {};

    int baseEnchantability() default -1;

    int levelMultiplier() default 10;

    EventHandler[] events() default {};

    boolean forceTreasure() default false;

    boolean isCurse() default false;

    @Target({})
    @Retention(RetentionPolicy.RUNTIME)
    @interface EventHandler {
        EnchantmentEventType type();

        EventPriority priority() default EventPriority.NORMAL;
    }
}