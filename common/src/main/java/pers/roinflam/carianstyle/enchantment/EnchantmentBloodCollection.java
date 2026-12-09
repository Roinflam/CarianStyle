package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

@AutoRegisterEnchantment(id = "blood_collection", category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL, rarity = EnchantmentRarity.RARE, type = EnchantType.WEAPON, slots = {EnchantSlot.MAINHAND}, conflictsWith = {EnchantmentScarletCorruption.class, EnchantmentFireGivesPower.class, EnchantmentFireDevoured.class, EnchantmentVicDragonThunder.class, EnchantmentDarkMoon.class})
public class EnchantmentBloodCollection extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.blood_collection.desc，描述里的数是写死的

    private static final String VALUE_ID = "blood_collection";

    private static final EnchantmentValues.Handle BONUS_DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "bonus_damage_per_level",
                    0.15D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle HEAL_MULTIPLIER =
            EnchantmentValues.define(VALUE_ID, "heal_multiplier",
                    0.02D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle HEAL_MULTIPLIER_WITH_SLASH =
            EnchantmentValues.define(VALUE_ID, "heal_multiplier_with_slash",
                    0.04D, 0.0D, 1.0D);

    public EnchantmentBloodCollection() { super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND}); }

    @Override
    protected void onHurtAsAttacker(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();
        int effectiveLevel = level;
        effectiveLevel = capLevel(effectiveLevel, 10);
        if (!isFullyCharged(ctx.getHolder())) return;
        float lostHealthRatio = 1 - attacker.getHealth() / attacker.getMaxHealth();
        float bonusDamage = ctx.getDamage() * lostHealthRatio * effectiveLevel * (float) BONUS_DAMAGE_PER_LEVEL.get();
        ctx.addDamage(bonusDamage);
        float healMultiplier = (float) HEAL_MULTIPLIER.get();
        Enchantment bloodSlash = EnchantmentRegistry.getEnchantmentByClass(EnchantmentBloodSlash.class);
        if (bloodSlash != null) {
            ItemStack mainHand = attacker.getItemInHand(InteractionHand.MAIN_HAND);
            if (!mainHand.isEmpty() && EnchantmentHelper.getItemEnchantmentLevel(bloodSlash, mainHand) > 0) {
                healMultiplier = (float) HEAL_MULTIPLIER_WITH_SLASH.get();
            }
        }
        attacker.heal(attacker.getMaxHealth() * lostHealthRatio * effectiveLevel * healMultiplier);
    }

    @Override public int getMinCost(int l) { return (int)((25 + (l - 1) * 15) * ConfigLoader.enchantingDifficulty); }
    @Override public int getMaxCost(int l) { return getMinCost(l) + 50; }
}
