package pers.roinflam.carianstyle.dynamicattr;

import javax.annotation.Nonnull;
import java.util.HashMap;
import java.util.Map;

public class ClientSyncAttribute {

    private static final Map<DynamicAttribute, Integer> EFFECT_SERIAL_MAP = new HashMap<>();

    public static void register(@Nonnull DynamicAttribute attribute, int serialNumber) {
        EFFECT_SERIAL_MAP.put(attribute, serialNumber);
    }

    public static Integer getEffectSerialNumber(@Nonnull DynamicAttribute attribute) {
        return EFFECT_SERIAL_MAP.get(attribute);
    }

    public static boolean needsClientSync(@Nonnull DynamicAttribute attribute) {
        return EFFECT_SERIAL_MAP.containsKey(attribute);
    }
}