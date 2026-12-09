package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

@AutoRegisterEnchantment(
        id = "godskin_swaddling",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND}
)
public class EnchantmentGodskinSwaddling extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.godskin_swaddling.desc，描述里的数是写死的

    private static final String VALUE_ID = "godskin_swaddling";

    private static final EnchantmentValues.Handle COUNTER_EXPIRY =
            EnchantmentValues.define(VALUE_ID, "counter_expiry",
                    6000, 20, 72000);

    private static final EnchantmentValues.Handle TRIGGER_COUNT =
            EnchantmentValues.define(VALUE_ID, "trigger_count",
                    3, 1, 50);

    private static final EnchantmentValues.Handle BASE_HEAL_RATIO =
            EnchantmentValues.define(VALUE_ID, "base_heal_ratio",
                    0.03D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle HEAL_PER_EXTRA_LEVEL =
            EnchantmentValues.define(VALUE_ID, "heal_per_extra_level",
                    0.01D, 0.0D, 1.0D);


    private static final String ATTACK_COUNTER = "godskin_swaddling_attack";

    public EnchantmentGodskinSwaddling() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onDamageAsAttackerLowest(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();

        // 要满蓄力：计数和这一下打多少无关，连点（尤其打一群时）能成倍刷出回血
        if (!isFullyCharged(attacker)) {
            return;
        }

        int currentCount = EnchantmentDataManager.getCounter(ATTACK_COUNTER, attacker.getUUID());

        if (currentCount == TRIGGER_COUNT.getInt()) {
            EnchantmentDataManager.resetCounter(ATTACK_COUNTER, attacker.getUUID());

            float healAmount = attacker.getMaxHealth() * (float) BASE_HEAL_RATIO.get()
                + attacker.getMaxHealth() * (level - 1) * (float) HEAL_PER_EXTRA_LEVEL.get();
            attacker.heal(healAmount);
        } else {
            EnchantmentDataManager.incrementCounter(ATTACK_COUNTER, attacker.getUUID(), COUNTER_EXPIRY.getInt());
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((20 + (enchantmentLevel - 1) * 10) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
