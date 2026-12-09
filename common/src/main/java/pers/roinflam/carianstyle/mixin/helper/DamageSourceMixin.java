package pers.roinflam.carianstyle.mixin.helper;

import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pers.roinflam.carianstyle.api.accessor.DamageSourceAccessor;

import java.util.HashSet;
import java.util.Set;

// 补回 1.12.2 那种可变的伤害源：临时标签只挂在这一个实例上
@Mixin(DamageSource.class)
public class DamageSourceMixin implements DamageSourceAccessor {

    @Unique
    private Set<TagKey<DamageType>> carianstyle$temporaryTags = null;

    @Unique
    private Set<TagKey<DamageType>> carianstyle$getOrCreateTags() {
        if (carianstyle$temporaryTags == null) {
            carianstyle$temporaryTags = new HashSet<>();
        }
        return carianstyle$temporaryTags;
    }

    @Override
    public Set<TagKey<DamageType>> carianstyle$getTemporaryTags() {
        return carianstyle$getOrCreateTags();
    }

    @Override
    public void carianstyle$addTemporaryTag(TagKey<DamageType> tag) {
        carianstyle$getOrCreateTags().add(tag);
    }

    @Override
    public void carianstyle$removeTemporaryTag(TagKey<DamageType> tag) {
        if (carianstyle$temporaryTags != null) {
            carianstyle$temporaryTags.remove(tag);
        }
    }

    @Override
    public void carianstyle$clearTemporaryTags() {
        if (carianstyle$temporaryTags != null) {
            carianstyle$temporaryTags.clear();
        }
    }

    @Override
    public boolean carianstyle$hasTemporaryTag(TagKey<DamageType> tag) {
        return carianstyle$temporaryTags != null && carianstyle$temporaryTags.contains(tag);
    }

    @Inject(method = "is(Lnet/minecraft/tags/TagKey;)Z", at = @At("HEAD"), cancellable = true)
    private void onIsTag(TagKey<DamageType> tag, CallbackInfoReturnable<Boolean> cir) {
        if (carianstyle$hasTemporaryTag(tag)) {
            cir.setReturnValue(true);
        }
    }
}