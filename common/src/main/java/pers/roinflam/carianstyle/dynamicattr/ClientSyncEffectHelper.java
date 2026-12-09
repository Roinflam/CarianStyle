package pers.roinflam.carianstyle.dynamicattr;

import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.dynamicattr.dynamiceffect.DynamicAttributes;
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;

import javax.annotation.Nonnull;

public class ClientSyncEffectHelper {

    public static void onAttributeApplied(@Nonnull LivingEntity entity, @Nonnull DynamicAttribute attribute) {
        if (entity.level().isClientSide) {
            return;
        }

        if (ClientSyncAttribute.needsClientSync(attribute)) {
            Integer serialNumber = ClientSyncAttribute.getEffectSerialNumber(attribute);
            if (serialNumber != null) {
                ClientSyncEffectManager.addEntity(entity, serialNumber);
            }
        }
    }

    public static void onAttributeRemoved(@Nonnull LivingEntity entity, @Nonnull DynamicAttribute attribute) {
        if (entity.level().isClientSide) {
            return;
        }

        if (ClientSyncAttribute.needsClientSync(attribute)) {
            Integer serialNumber = ClientSyncAttribute.getEffectSerialNumber(attribute);
            if (serialNumber != null) {
                ClientSyncEffectManager.removeEntity(entity, serialNumber);
            }
        }
    }

    public static void clearAllEffects(@Nonnull LivingEntity entity) {
        if (entity.level().isClientSide) {
            return;
        }

        for (DynamicAttribute attribute : getAllClientSyncAttributes()) {
            Integer serialNumber = ClientSyncAttribute.getEffectSerialNumber(attribute);
            if (serialNumber != null) {
                ClientSyncEffectManager.removeEntity(entity, serialNumber);
            }
        }
    }

    private static DynamicAttribute[] getAllClientSyncAttributes() {
        return new DynamicAttribute[] {
                DynamicAttributes.DOOMED_DEATH_BURNING,
                DynamicAttributes.DESTRUCTION_FIRE_BURNING,
                DynamicAttributes.EPILEPSY_FIRE_BURNING,
                DynamicAttributes.STEALTH,
                DynamicAttributes.CRAGBLADE
        };
    }
}