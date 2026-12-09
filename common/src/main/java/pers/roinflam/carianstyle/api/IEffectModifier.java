package pers.roinflam.carianstyle.api;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** 附魔实现它，可以在药水效果加到实体身上之前改掉；等级从哪件装备取由附魔自己定。 */
public interface IEffectModifier {

    /** 从哪里取等级（护甲累加、手持、主手）由实现自己定；返回 0 表示实体没有这个附魔。 */
    int getEnchantmentLevel(@NotNull LivingEntity entity);

    /** 实体即将获得药水效果时调；返回 null 表示不改。 */
    @Nullable
    MobEffectInstance modifyEffect(@NotNull LivingEntity entity,
                                   @NotNull MobEffectInstance effectInstance,
                                   int enchantmentLevel);
}