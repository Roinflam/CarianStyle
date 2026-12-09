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
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

@AutoRegisterEnchantment(
        id = "fire_gives_power",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.UNCOMMON,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND}
)
public class EnchantmentFireGivesPower extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.fire_gives_power.desc，描述里的数是写死的

    private static final String VALUE_ID = "fire_gives_power";

    private static final EnchantmentValues.Handle BONUS_DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "bonus_damage_per_level",
                    0.075D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle REDUCTION_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "reduction_per_level",
                    0.0375D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle IGNITE_SECONDS =
            EnchantmentValues.define(VALUE_ID, "ignite_seconds",
                    10, 1, 300);

    public EnchantmentFireGivesPower() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onDamageAsAttackerLow(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();

        if (attacker.getRemainingFireTicks() > 0) {
            if (attacker.getRemainingFireTicks() < 200) {
                attacker.setSecondsOnFire(IGNITE_SECONDS.getInt());
            }
            float bonusDamage = ctx.getDamage() * level * (float) BONUS_DAMAGE_PER_LEVEL.get();
            ctx.addDamage(bonusDamage);
        } else {
            if (!(attacker instanceof Player) || !((Player) attacker).isCreative()) {
                attacker.setSecondsOnFire(IGNITE_SECONDS.getInt());
            }
        }
    }

    @Override
    protected void onDamageAsVictimLow(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity victim = ctx.getHolder();

        if (victim.getRemainingFireTicks() <= 0) {
            return;
        }

        if (ctx.canHarmInCreative() || ctx.isMagicDamage()) {
            return;
        }

        float reduction = ctx.getDamage() * level * (float) REDUCTION_PER_LEVEL.get();
        ctx.reduceDamage(reduction);
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((5 + (enchantmentLevel - 1) * 10) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
