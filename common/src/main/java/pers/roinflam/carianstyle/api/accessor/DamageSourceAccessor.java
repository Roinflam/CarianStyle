package pers.roinflam.carianstyle.api.accessor;

import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;

import java.util.Set;

/**
 * DamageSource 的临时标签。
 * 要放在 mixin 包外面，mixin 包里的类普通代码引用不了。
 */
public interface DamageSourceAccessor {

    Set<TagKey<DamageType>> carianstyle$getTemporaryTags();

    void carianstyle$addTemporaryTag(TagKey<DamageType> tag);

    void carianstyle$removeTemporaryTag(TagKey<DamageType> tag);

    void carianstyle$clearTemporaryTags();

    boolean carianstyle$hasTemporaryTag(TagKey<DamageType> tag);
}