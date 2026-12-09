package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

@AutoRegisterEnchantment(
        id = "furnace_feather",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.ARMOR,
        slots = {EnchantSlot.HEAD, EnchantSlot.CHEST, EnchantSlot.LEGS, EnchantSlot.FEET},
        forceTreasure = true
)
public class EnchantmentFurnaceFeather extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.furnace_feather.desc，描述里的数是写死的

    private static final String VALUE_ID = "furnace_feather";

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle INVULNERABLE_FACTOR =
            EnchantmentValues.define(VALUE_ID, "invulnerable_factor",
                    1.5D, 0.0D, 10.0D);

    private static final EnchantmentValues.Handle EFFECT_TICKS_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "effect_ticks_per_level",
                    40, 1, 1200);

    private static final EnchantmentValues.Handle DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "damage_per_level",
                    0.5D, 0.0D, 5.0D);

    public EnchantmentFurnaceFeather() {
        super(EnchantmentCategory.ARMOR, new EquipmentSlot[]{
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET
        });
    }

    @Override
    protected void onDamageAsVictimLowest(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity victim = ctx.getHolder();

        // 分发器每件回调一次，全身只在扫到的第一件上结算：每件各乘一次的话四件 Ⅲ 级约 ×39
        int totalLevel = 0;
        int highestLevel = 0;
        ItemStack firstPiece = null;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = victim.getItemBySlot(slot);
            int pieceLevel = applyLevelLimit(EnchantmentHelper.getItemEnchantmentLevel(this, stack));
            if (pieceLevel > 0) {
                if (firstPiece == null) {
                    firstPiece = stack;
                }
                totalLevel += pieceLevel;
                highestLevel = Math.max(highestLevel, pieceLevel);
            }
        }
        if (ctx.getEnchantedItem() != firstPiece) {
            return;
        }

        int effectiveLevel = capLevel(highestLevel, LEVEL_CAP.getInt());

        victim.invulnerableTime = (int) (victim.invulnerableDuration +
                victim.invulnerableDuration / 2.0 * effectiveLevel * INVULNERABLE_FACTOR.get());

        victim.addEffect(new MobEffectInstance(
                MobEffects.MOVEMENT_SPEED,
                effectiveLevel * EFFECT_TICKS_PER_LEVEL.getInt(),
                effectiveLevel - 1
        ));

        victim.addEffect(new MobEffectInstance(
                MobEffects.JUMP,
                effectiveLevel * EFFECT_TICKS_PER_LEVEL.getInt(),
                effectiveLevel - 1
        ));

        ctx.multiplyDamage(1 + (float) DAMAGE_PER_LEVEL.get() * totalLevel);
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((10 + (enchantmentLevel - 1) * 10) * ConfigLoader.enchantingDifficulty);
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
