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
import pers.roinflam.carianstyle.dynamicattr.ClientSyncEffectHelper;
import pers.roinflam.carianstyle.dynamicattr.dynamiceffect.DynamicAttributes;
import pers.roinflam.carianstyle.source.NewDamageSource;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.helper.dot.DamageOverTimeManager;

@AutoRegisterEnchantment(
        id = "howl_shabriri",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND}
)
public class EnchantmentHowlShabriri extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.howl_shabriri.desc，描述里的数是写死的

    private static final String VALUE_ID = "howl_shabriri";

    private static final EnchantmentValues.Handle SELF_DOT_DURATION =
            EnchantmentValues.define(VALUE_ID, "self_dot_duration",
                    60, 1, 1200);

    private static final EnchantmentValues.Handle SELF_DOT_DELAY =
            EnchantmentValues.define(VALUE_ID, "self_dot_delay",
                    5, 0, 200);

    private static final EnchantmentValues.Handle MAX_AMPLIFIER =
            EnchantmentValues.define(VALUE_ID, "max_amplifier",
                    5, 0, 127);

    private static final EnchantmentValues.Handle BONUS_DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "bonus_damage_per_level",
                    0.15D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle SELF_DAMAGE_RATIO =
            EnchantmentValues.define(VALUE_ID, "self_damage_ratio",
                    0.05D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle STACK_SECONDS_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "stack_seconds_per_level",
                    3, 1, 120);

    public EnchantmentHowlShabriri() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onDamageAsAttackerLowest(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();
        LivingEntity victim = ctx.getVictim();

        if (victim == null) {
            return;
        }

        if (!isFullyCharged(attacker)) {
            return;
        }

        int currentAmplifier = DynamicAttributeManager.getAmplifier(victim, DynamicAttributes.HOWL_SHABRIRI);

        if (currentAmplifier >= MAX_AMPLIFIER.getInt()) {
            float bonusDamage = ctx.getDamage() * level * (float) BONUS_DAMAGE_PER_LEVEL.get();
            ctx.addDamage(bonusDamage);
        }

        int newAmplifier = currentAmplifier < 0 ? 0 : Math.min(currentAmplifier + 1, MAX_AMPLIFIER.getInt());
        DynamicAttributeManager.apply(victim,
                DynamicAttributes.HOWL_SHABRIRI.createInstance(level * STACK_SECONDS_PER_LEVEL.getInt() * 20, newAmplifier));

        if (!(attacker instanceof Player) || !((Player) attacker).isCreative()) {
            DynamicAttributeManager.apply(attacker,
                    DynamicAttributes.EPILEPSY_FIRE_BURNING.createInstance(3 * 20 + 5, 0));
            ClientSyncEffectHelper.onAttributeApplied(attacker, DynamicAttributes.EPILEPSY_FIRE_BURNING);

            float selfDamagePerTick = attacker.getMaxHealth() * (float) SELF_DAMAGE_RATIO.get() / SELF_DOT_DURATION.getInt();
            DamageOverTimeManager.applySelfLinear(
                    attacker, selfDamagePerTick, SELF_DOT_DURATION.getInt(), SELF_DOT_DELAY.getInt(),
                    NewDamageSource.epilepsyFire(attacker.level())
            );
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((25 + (enchantmentLevel - 1) * 10) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
