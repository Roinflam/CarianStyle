package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeManager;
import pers.roinflam.carianstyle.dynamicattr.dynamiceffect.DynamicAttributes;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

@AutoRegisterEnchantment(
        id = "millicent_prosthesis",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND},
        conflictsWith = {
                EnchantmentScarletCorruption.class,
                EnchantmentFireGivesPower.class,
                EnchantmentFireDevoured.class,
                EnchantmentVicDragonThunder.class,
                EnchantmentDarkMoon.class,
                EnchantmentRedFeatheredBranchsword.class,
                EnchantmentBlueFeatheredBranchsword.class
        }
)
public class EnchantmentMillicentProsthesis extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.millicent_prosthesis.desc，描述里的数是写死的

    private static final String VALUE_ID = "millicent_prosthesis";

    private static final EnchantmentValues.Handle DAMAGE_PER_LEVEL_FULL =
            EnchantmentValues.define(VALUE_ID, "damage_per_level_full",
                    0.1D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle DAMAGE_PER_LEVEL_PARTIAL =
            EnchantmentValues.define(VALUE_ID, "damage_per_level_partial",
                    0.05D, 0.0D, 5.0D);

    public EnchantmentMillicentProsthesis() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onAttackLowest(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();

        if (attacker instanceof Player) {
            if (!isJustSwung((Player) attacker)) {
                return;
            }
        }

        int currentAmplifier = DynamicAttributeManager.getAmplifier(attacker, DynamicAttributes.ATTACK_BOOST);

        if (currentAmplifier < 0) {
            DynamicAttributeManager.apply(attacker,
                    DynamicAttributes.ATTACK_BOOST.createInstance(30, level - 1));
        } else if (currentAmplifier < level * 7 - 1) {
            DynamicAttributeManager.apply(attacker,
                    DynamicAttributes.ATTACK_BOOST.createInstance(30, currentAmplifier + level));
        } else {
            DynamicAttributeManager.apply(attacker,
                    DynamicAttributes.ATTACK_BOOST.createInstance(60, level * 16 - 1));
        }
    }

    @Override
    protected void onHurtAsAttacker(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();

        int currentAmplifier = DynamicAttributeManager.getAmplifier(attacker, DynamicAttributes.ATTACK_BOOST);

        if (currentAmplifier >= level * 7 - 1) {
            ctx.addDamage(ctx.getDamage() * level * (float) DAMAGE_PER_LEVEL_FULL.get());
        } else if (currentAmplifier >= 0) {
            ctx.addDamage(ctx.getDamage() * level * (float) DAMAGE_PER_LEVEL_PARTIAL.get());
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((30 + (enchantmentLevel - 1) * 25) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
