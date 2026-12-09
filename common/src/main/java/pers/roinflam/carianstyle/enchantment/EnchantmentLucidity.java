package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.api.IEffectModifier;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

@AutoRegisterEnchantment(
        id = "lucidity",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.UNCOMMON,
        type = EnchantType.ARMOR,
        slots = {EnchantSlot.HEAD, EnchantSlot.CHEST, EnchantSlot.LEGS, EnchantSlot.FEET},
        forceTreasure = true
)
public class EnchantmentLucidity extends EnchantmentBase implements IEffectModifier {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.lucidity.desc，描述里的数是写死的

    private static final String VALUE_ID = "lucidity";

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle DURATION_REDUCTION_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "duration_reduction_per_level",
                    0.15D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle AMPLIFIER_BONUS =
            EnchantmentValues.define(VALUE_ID, "amplifier_bonus",
                    1, 0, 20);

    public EnchantmentLucidity() {
        super(EnchantmentCategory.ARMOR, new EquipmentSlot[]{
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET
        });
    }

    @Override
    public int getEnchantmentLevel(@NotNull LivingEntity entity) {
        int totalLevel = 0;
        for (ItemStack armor : entity.getArmorSlots()) {
            if (!armor.isEmpty()) {
                totalLevel += EnchantmentHelper.getItemEnchantmentLevel(this, armor);
            }
        }

        totalLevel = applyLevelLimit(this, totalLevel, LEVEL_CAP.getInt());

        return totalLevel;
    }

    @Nullable
    @Override
    public MobEffectInstance modifyEffect(@NotNull LivingEntity entity,
                                          @NotNull MobEffectInstance effectInstance,
                                          int enchantmentLevel) {
        if (enchantmentLevel <= 0) {
            return null;
        }

        MobEffect effect = effectInstance.getEffect();

        // 无限时长的不处理：时长 -1 走下面的公式会被抬成 1 tick
        if (effect.isInstantenous()
                || !effectInstance.isVisible()
                || effectInstance.isInfiniteDuration()
                || !effect.getCategory().equals(MobEffectCategory.HARMFUL)) {
            return null;
        }

        int originalDuration = effectInstance.getDuration();
        int newDuration = (int) (originalDuration
                * (1.0 - enchantmentLevel * DURATION_REDUCTION_PER_LEVEL.get()));

        newDuration = Math.max(newDuration, 1);

        return new MobEffectInstance(
                effect,
                newDuration,
                effectInstance.getAmplifier() + AMPLIFIER_BONUS.getInt(),
                effectInstance.isAmbient(),
                effectInstance.isVisible(),
                effectInstance.showIcon()
        );
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((10 + (enchantmentLevel - 1) * 25) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
