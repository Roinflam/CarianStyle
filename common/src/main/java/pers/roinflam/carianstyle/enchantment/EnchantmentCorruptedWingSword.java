package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.entity.EquipmentSlot;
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
import pers.roinflam.carianstyle.utils.helper.task.SynchronizationTask;

@AutoRegisterEnchantment(
        id = "corrupted_wing_sword",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.UNCOMMON,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND}
)
public class EnchantmentCorruptedWingSword extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.corrupted_wing_sword.desc，描述里的数是写死的

    private static final String VALUE_ID = "corrupted_wing_sword";

    private static final EnchantmentValues.Handle MAX_COMBO =
            EnchantmentValues.define(VALUE_ID, "max_combo",
                    20, 1, 200);

    private static final EnchantmentValues.Handle DECAY_DELAY =
            EnchantmentValues.define(VALUE_ID, "decay_delay",
                    300, 20, 12000);

    private static final EnchantmentValues.Handle COMBO_DIVISOR =
            EnchantmentValues.define(VALUE_ID, "combo_divisor",
                    4.0D, 0.5D, 100.0D);

    private static final EnchantmentValues.Handle DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "damage_per_level",
                    0.03D, 0.0D, 2.0D);


    private static final String COMBO_COUNTER_KEY = "corrupted_wing_sword_combo";

    public EnchantmentCorruptedWingSword() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onHurtAsAttacker(@NotNull EnchantmentContext ctx, int level) {
        if (ctx.isHolderPlayer() && !isJustSwung(ctx.getHolderAsPlayer())) {
            return;
        }

        int currentCombo = EnchantmentDataManager.getCounter(COMBO_COUNTER_KEY, ctx.getHolder().getUUID());
        int maxCombo = MAX_COMBO.getInt();

        int newCombo;
        if (currentCombo < maxCombo) {
            newCombo = EnchantmentDataManager.incrementCounter(COMBO_COUNTER_KEY, ctx.getHolder().getUUID());

            new SynchronizationTask(DECAY_DELAY.getInt()) {
                @Override
                public void run() {
                    int combo = EnchantmentDataManager.getCounter(COMBO_COUNTER_KEY, ctx.getHolder().getUUID());
                    if (combo > 1) {
                        EnchantmentDataManager.setCounter(COMBO_COUNTER_KEY, ctx.getHolder().getUUID(), combo - 1);
                    } else {
                        EnchantmentDataManager.resetCounter(COMBO_COUNTER_KEY, ctx.getHolder().getUUID());
                    }
                }
            }.start();
        } else {
            // 到上限后增伤照样按上限算，不然连击打满反而没了增伤，要等衰减掉一层才回来
            newCombo = maxCombo;
        }

        float damageBonus = ctx.getDamage() * (float) (newCombo / COMBO_DIVISOR.get())
            * (float) DAMAGE_PER_LEVEL.get() * level;
        ctx.addDamage(damageBonus);
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((15 + (enchantmentLevel - 1) * 5) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
