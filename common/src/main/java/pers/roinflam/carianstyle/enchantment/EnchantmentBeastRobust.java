package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.effect.MobEffect;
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
        id = "beast_robust",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.VERY_RARE,
        type = EnchantType.ARMOR_CHEST,
        slots = {EnchantSlot.CHEST},
        forceTreasure = true
)
public class EnchantmentBeastRobust extends EnchantmentBase implements IEffectModifier {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.beast_robust.desc，描述里的数是写死的

    private static final String VALUE_ID = "beast_robust";

    private static final EnchantmentValues.Handle MAX_AMPLIFIER =
            EnchantmentValues.define(VALUE_ID, "max_amplifier",
                    100, 0, 127);

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle DURATION_RATIO =
            EnchantmentValues.define(VALUE_ID, "duration_ratio",
                    0.4D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle AMPLIFIER_MULTIPLIER =
            EnchantmentValues.define(VALUE_ID, "amplifier_multiplier",
                    2, 1, 20);


    public EnchantmentBeastRobust() {
        super(EnchantmentCategory.ARMOR_CHEST, new EquipmentSlot[]{EquipmentSlot.CHEST});
    }

    @Override
    public int getEnchantmentLevel(@NotNull LivingEntity entity) {
        ItemStack chest = entity.getItemBySlot(EquipmentSlot.CHEST);
        if (chest.isEmpty()) {
            return 0;
        }

        int level = EnchantmentHelper.getItemEnchantmentLevel(this, chest);

        level = applyLevelLimit(this, level, LEVEL_CAP.getInt());

        return level;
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

        // 无限时长的不处理：时长 -1 按比例缩放会取整成 0，效果当场消失
        if (effect.isInstantenous() || !effectInstance.isVisible() || effectInstance.isInfiniteDuration()) {
            return null;
        }

        int newDuration = (int) (effectInstance.getDuration() * DURATION_RATIO.get());
        int newAmplifier = Math.min(effectInstance.getAmplifier() * AMPLIFIER_MULTIPLIER.getInt() + 1, MAX_AMPLIFIER.getInt());

        return new MobEffectInstance(
                effect,
                newDuration,
                newAmplifier,
                effectInstance.isAmbient(),
                effectInstance.isVisible(),
                effectInstance.showIcon()
        );
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) (35 * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
