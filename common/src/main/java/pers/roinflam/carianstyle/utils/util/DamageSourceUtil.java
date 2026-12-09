package pers.roinflam.carianstyle.utils.util;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.api.accessor.DamageSourceAccessor;

public class DamageSourceUtil {

    public static boolean isMagicDamage(@NotNull DamageSource source) {
        String msgId = source.getMsgId().toLowerCase();
        return msgId.contains("magic") || source.is(DamageTypeTags.WITCH_RESISTANT_TO);
    }

    public static boolean isFireDamage(@NotNull DamageSource source) {
        return source.is(DamageTypeTags.IS_FIRE);
    }

    public static boolean isPhysicalDamage(@NotNull DamageSource source) {
        return !isMagicDamage(source);
    }

    public static boolean isProjectileDamage(@NotNull DamageSource source) {
        return source.is(DamageTypeTags.IS_PROJECTILE);
    }

    public static boolean isExplosionDamage(@NotNull DamageSource source) {
        return source.is(DamageTypeTags.IS_EXPLOSION);
    }

    // 下面这些都是临时标签，只挂在这一个 DamageSource 实例上，不影响同类型的其它实例
    @NotNull
    public static DamageSource setBypassesArmor(@NotNull DamageSource source) {
        ((DamageSourceAccessor) source).carianstyle$addTemporaryTag(DamageTypeTags.BYPASSES_ARMOR);
        return source;
    }

    @NotNull
    public static DamageSource setBypassesArmor(@NotNull DamageSource source, boolean bypassesArmor) {
        if (bypassesArmor) {
            return setBypassesArmor(source);
        }
        return source;
    }

    @NotNull
    public static DamageSource setBypassesShield(@NotNull DamageSource source) {
        ((DamageSourceAccessor) source).carianstyle$addTemporaryTag(DamageTypeTags.BYPASSES_SHIELD);
        return source;
    }

    @NotNull
    public static DamageSource setBypassesInvulnerability(@NotNull DamageSource source) {
        ((DamageSourceAccessor) source).carianstyle$addTemporaryTag(DamageTypeTags.BYPASSES_INVULNERABILITY);
        return source;
    }

    @NotNull
    public static DamageSource setBypassesCooldown(@NotNull DamageSource source) {
        ((DamageSourceAccessor) source).carianstyle$addTemporaryTag(DamageTypeTags.BYPASSES_COOLDOWN);
        return source;
    }

    @NotNull
    public static DamageSource setBypassesEffects(@NotNull DamageSource source) {
        ((DamageSourceAccessor) source).carianstyle$addTemporaryTag(DamageTypeTags.BYPASSES_EFFECTS);
        return source;
    }

    @NotNull
    public static DamageSource setBypassesResistance(@NotNull DamageSource source) {
        ((DamageSourceAccessor) source).carianstyle$addTemporaryTag(DamageTypeTags.BYPASSES_RESISTANCE);
        return source;
    }

    @NotNull
    public static DamageSource setBypassesEnchantments(@NotNull DamageSource source) {
        ((DamageSourceAccessor) source).carianstyle$addTemporaryTag(DamageTypeTags.BYPASSES_ENCHANTMENTS);
        return source;
    }

    @NotNull
    public static DamageSource setMagicDamage(@NotNull DamageSource source) {
        ((DamageSourceAccessor) source).carianstyle$addTemporaryTag(DamageTypeTags.WITCH_RESISTANT_TO);
        return source;
    }

    @NotNull
    public static DamageSource setFireDamage(@NotNull DamageSource source) {
        ((DamageSourceAccessor) source).carianstyle$addTemporaryTag(DamageTypeTags.IS_FIRE);
        return source;
    }

    @NotNull
    public static DamageSource setProjectileDamage(@NotNull DamageSource source) {
        ((DamageSourceAccessor) source).carianstyle$addTemporaryTag(DamageTypeTags.IS_PROJECTILE);
        return source;
    }

    @NotNull
    public static DamageSource setExplosionDamage(@NotNull DamageSource source) {
        ((DamageSourceAccessor) source).carianstyle$addTemporaryTag(DamageTypeTags.IS_EXPLOSION);
        return source;
    }

    @NotNull
    public static DamageSource addTag(@NotNull DamageSource source, @NotNull TagKey<DamageType> tag) {
        ((DamageSourceAccessor) source).carianstyle$addTemporaryTag(tag);
        return source;
    }

    @NotNull
    public static DamageSource removeTag(@NotNull DamageSource source, @NotNull TagKey<DamageType> tag) {
        ((DamageSourceAccessor) source).carianstyle$removeTemporaryTag(tag);
        return source;
    }

    @NotNull
    public static DamageSource clearTags(@NotNull DamageSource source) {
        ((DamageSourceAccessor) source).carianstyle$clearTemporaryTags();
        return source;
    }

    public static boolean hasTemporaryTag(@NotNull DamageSource source, @NotNull TagKey<DamageType> tag) {
        return ((DamageSourceAccessor) source).carianstyle$hasTemporaryTag(tag);
    }
}