package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.enchantment.Enchantment;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeManager;
import pers.roinflam.carianstyle.dynamicattr.dynamiceffect.DynamicAttributes;
import pers.roinflam.carianstyle.init.CarianStyleEnchantments;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

@AutoRegisterEnchantment(
        id = "invisible_weapon",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.RARE,
        customType = "ARMS",
        slots = {EnchantSlot.MAINHAND},
        forceTreasure = true
)
public class EnchantmentInvisibleWeapon extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.invisible_weapon.desc，描述里的数是写死的

    private static final String VALUE_ID = "invisible_weapon";

    private static final EnchantmentValues.Handle ARROW_BONUS_MAGNIFICATION =
            EnchantmentValues.define(VALUE_ID, "arrow_bonus_magnification",
                    2, 0, 20);

    private static final EnchantmentValues.Handle STEALTH_TICKS_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "stealth_ticks_per_level",
                    20, 1, 400);

    public EnchantmentInvisibleWeapon() {
        // 类型以构造函数为准：createEnchantmentInstance 走无参构造时会丢掉注解里的 customType，两边要一致
        super(CarianStyleEnchantments.getCustomEnchantmentCategory("ARMS"),
                new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onDamageAsAttackerHighest(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();
        DamageSource damageSource = ctx.getDamageSource();

        int magnification = 1;
        if (damageSource != null && damageSource.getDirectEntity() instanceof AbstractArrow) {
            magnification += ARROW_BONUS_MAGNIFICATION.getInt();
        }

        DynamicAttributeManager.apply(attacker,
                DynamicAttributes.STEALTH.createInstance(level * STEALTH_TICKS_PER_LEVEL.getInt() * magnification));
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((20 + (enchantmentLevel - 1) * 10) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }

    @Override
    protected boolean checkCompatibility(@NotNull Enchantment ench) {
        return super.checkCompatibility(ench)
                && !ench.equals(EnchantmentRegistry.getEnchantmentByClass(EnchantmentEmptyEpilepsyFire.class))
                && !ench.equals(EnchantmentRegistry.getEnchantmentByClass(EnchantmentHypnoticArrow.class));
    }
}
