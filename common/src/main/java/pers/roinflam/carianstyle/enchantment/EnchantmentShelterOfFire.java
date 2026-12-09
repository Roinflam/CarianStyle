package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.Enchantments;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

@AutoRegisterEnchantment(
        id = "shelter_of_fire",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.UNCOMMON,
        type = EnchantType.ARMOR,
        slots = {EnchantSlot.HEAD, EnchantSlot.CHEST, EnchantSlot.LEGS, EnchantSlot.FEET}
)
public class EnchantmentShelterOfFire extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.shelter_of_fire.desc，描述里的数是写死的

    private static final String VALUE_ID = "shelter_of_fire";

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle REDUCTION_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "reduction_per_level",
                    0.02D, 0.0D, 0.2D);

    private static final EnchantmentValues.Handle HEAL_INTERVAL_TICKS =
            EnchantmentValues.define(VALUE_ID, "heal_interval_ticks",
                    20, 1, 600);

    private static final EnchantmentValues.Handle HEAL_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "heal_per_level",
                    0.001D, 0.0D, 0.1D);

    public EnchantmentShelterOfFire() {
        super(EnchantmentCategory.ARMOR, new EquipmentSlot[]{
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET
        });
    }

    @Override
    protected void onDamageAsVictimLow(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity victim = ctx.getHolder();

        if (victim.getRemainingFireTicks() <= 0) {
            return;
        }

        int effectiveLevel = level;
        effectiveLevel = capLevel(effectiveLevel, LEVEL_CAP.getInt());

        float damageReduction = effectiveLevel * (float) REDUCTION_PER_LEVEL.get();

        if (damageReduction >= 1.0f) {
            ctx.cancelEvent();
        } else {
            ctx.multiplyDamage(1.0f - damageReduction);
        }
    }

    @Override
    protected void onPlayerTick(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity entity = ctx.getHolder();

        if (entity.getRemainingFireTicks() <= 0) {
            return;
        }

        if (!entity.isAlive()) {
            return;
        }

        // 不每 tick 回，免得每 tick 都走一遍 LivingHealEvent
        if (entity.tickCount % HEAL_INTERVAL_TICKS.getInt() != 0) {
            return;
        }

        int effectiveLevel = level;
        effectiveLevel = capLevel(effectiveLevel, LEVEL_CAP.getInt());

        float healAmount = entity.getMaxHealth() * effectiveLevel * (float) HEAL_PER_LEVEL.get();
        if (healAmount > 0) {
            entity.heal(healAmount);
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((25 + (enchantmentLevel - 1) * 5) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }

    @Override
    protected boolean checkCompatibility(@NotNull Enchantment ench) {
        return super.checkCompatibility(ench) && !ench.equals(Enchantments.ALL_DAMAGE_PROTECTION);
    }
}
