package pers.roinflam.carianstyle.source;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import pers.roinflam.carianstyle.utils.Reference;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public class NewDamageSource {

    public static final ResourceKey<DamageType> EPILEPSY_FIRE = create("epilepsy_fire");

    public static final ResourceKey<DamageType> FROSTBITE = create("frostbite");

    public static final ResourceKey<DamageType> SCARLET_ROT = create("scarlet_rot");

    public static final ResourceKey<DamageType> WAVE_STONE_MAGIC = create("wave_stone_magic");

    public static final ResourceKey<DamageType> HEMORRHAGE = create("hemorrhage");

    private static ResourceKey<DamageType> create(String name) {
        return ResourceKey.create(
                Registries.DAMAGE_TYPE,
                new ResourceLocation(Reference.MOD_ID, name)
        );
    }

    private NewDamageSource() {
    }

    // DamageSources.source() 是私有的，只能自己 new DamageSource
    @Nonnull
    public static DamageSource get(@Nonnull Level level, @Nonnull ResourceKey<DamageType> damageTypeKey) {
        Holder<DamageType> holder = level.registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(damageTypeKey);

        return new DamageSource(holder);
    }

    @Nonnull
    public static DamageSource get(
            @Nonnull Level level,
            @Nonnull ResourceKey<DamageType> damageTypeKey,
            @Nullable Entity directEntity) {

        Holder<DamageType> holder = level.registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(damageTypeKey);

        return new DamageSource(holder, directEntity);
    }

    @Nonnull
    public static DamageSource get(
            @Nonnull Level level,
            @Nonnull ResourceKey<DamageType> damageTypeKey,
            @Nullable Entity directEntity,
            @Nullable Entity causingEntity) {

        Holder<DamageType> holder = level.registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(damageTypeKey);

        return new DamageSource(holder, directEntity, causingEntity);
    }

    @Nonnull
    public static DamageSource epilepsyFire(@Nonnull Level level) {
        return get(level, EPILEPSY_FIRE);
    }

    @Nonnull
    public static DamageSource epilepsyFire(@Nonnull Level level, @Nullable Entity attacker) {
        return get(level, EPILEPSY_FIRE, attacker);
    }

    @Nonnull
    public static DamageSource frostbite(@Nonnull Level level) {
        return get(level, FROSTBITE);
    }

    @Nonnull
    public static DamageSource frostbite(@Nonnull Level level, @Nullable Entity attacker) {
        return get(level, FROSTBITE, attacker);
    }

    @Nonnull
    public static DamageSource scarletRot(@Nonnull Level level) {
        return get(level, SCARLET_ROT);
    }

    @Nonnull
    public static DamageSource scarletRot(@Nonnull Level level, @Nullable Entity attacker) {
        return get(level, SCARLET_ROT, attacker);
    }

    @Nonnull
    public static DamageSource waveStoneMagic(@Nonnull Level level) {
        return get(level, WAVE_STONE_MAGIC);
    }

    @Nonnull
    public static DamageSource waveStoneMagic(@Nonnull Level level, @Nullable Entity attacker) {
        return get(level, WAVE_STONE_MAGIC, attacker);
    }

    @Nonnull
    public static DamageSource hemorrhage(@Nonnull Level level) {
        return get(level, HEMORRHAGE);
    }

    @Nonnull
    public static DamageSource hemorrhage(@Nonnull Level level, @Nullable Entity attacker) {
        return get(level, HEMORRHAGE, attacker);
    }
}