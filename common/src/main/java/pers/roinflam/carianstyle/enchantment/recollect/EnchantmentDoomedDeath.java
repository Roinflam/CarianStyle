package pers.roinflam.carianstyle.enchantment.recollect;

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
import pers.roinflam.carianstyle.init.CarianStyleEnchantments;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.helper.dot.DamageOverTimeManager;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeInstance;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeManager;
import pers.roinflam.carianstyle.dynamicattr.dynamiceffect.DynamicAttributes;
import pers.roinflam.carianstyle.utils.util.BossUtil;

// 数值照原作「命定之死」：原作 2 秒内扣 2% 最大生命 + 20、最大生命 -10% 持续 45 秒，这里的 +20 换成本次伤害的 20%
// BOSS 持续伤害减半、最大生命降低不变，对应原作 DLC BOSS 只对命定之死的百分比掉血有抗性
@AutoRegisterEnchantment(
        id = "doomed_death",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.RECOLLECT,
        rarity = EnchantmentRarity.VERY_RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND}
)
public class EnchantmentDoomedDeath extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.doomed_death.desc，描述里的数是写死的

    private static final String VALUE_ID = "doomed_death";

    private static final EnchantmentValues.Handle DOT_DURATION =
            EnchantmentValues.define(VALUE_ID, "dot_duration",
                    40, 1, 1200);

    private static final EnchantmentValues.Handle DOT_DELAY =
            EnchantmentValues.define(VALUE_ID, "dot_delay",
                    5, 0, 200);

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle BURNING_SECONDS =
            EnchantmentValues.define(VALUE_ID, "burning_seconds",
                    2, 1, 120);

    private static final EnchantmentValues.Handle DOOM_SECONDS =
            EnchantmentValues.define(VALUE_ID, "doom_seconds",
                    45, 1, 120);

    private static final EnchantmentValues.Handle DAMAGE_RATIO =
            EnchantmentValues.define(VALUE_ID, "damage_ratio",
                    0.2D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle VICTIM_MAX_HEALTH_RATIO =
            EnchantmentValues.define(VALUE_ID, "victim_max_health_ratio",
                    0.02D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle MAX_HEALTH_REDUCTION =
            EnchantmentValues.define(VALUE_ID, "max_health_reduction",
                    0.1D, 0.0D, 0.9D);

    private static final EnchantmentValues.Handle BOSS_MULTIPLIER =
            EnchantmentValues.define(VALUE_ID, "boss_multiplier",
                    0.5D, 0.0D, 1.0D);

    public EnchantmentDoomedDeath() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onHurtAsAttackerLowest(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();
        LivingEntity victim = ctx.getVictim();

        if (victim == null || victim.level().isClientSide) {
            return;
        }

        int effectiveLevel = level;
        effectiveLevel = capLevel(effectiveLevel, LEVEL_CAP.getInt());

        if (ctx.isHolderPlayer() && !isJustSwung(ctx.getHolderAsPlayer())) {
            return;
        }

        float multiplier = BossUtil.isBoss(victim) ? (float) BOSS_MULTIPLIER.get() : 1.0F;

        // 先按挂减益之前的最大生命算持续伤害总量，再挂最大生命降低
        int duration = DOT_DURATION.getInt();
        float totalDamage = (ctx.getDamage() * (float) DAMAGE_RATIO.get()
                + victim.getMaxHealth() * (float) VICTIM_MAX_HEALTH_RATIO.get()) * multiplier;
        float baseDamagePerTick = totalDamage / duration;

        DynamicAttributeManager.apply(
                victim,
                DynamicAttributes.DOOMED_DEATH_BURNING.createInstance(BURNING_SECONDS.getInt() * 20 + 5, 0)
        );

        DynamicAttributeInstance doom = DynamicAttributes.doomedDeath(
                DOOM_SECONDS.getInt() * 20 + 5, MAX_HEALTH_REDUCTION.get());
        if (doom != null) {
            DynamicAttributeManager.apply(victim, doom);
        }

        // elapsed 从 1 数到 duration，平均正好是 (duration + 1) / 2，所以总量恰好是 base × duration
        float halfSpan = (duration + 1) / 2.0F;
        DamageOverTimeManager.applyScaling(
                victim,
                baseDamagePerTick,
                duration,
                DOT_DELAY.getInt(),
                ctx.getDamageSource(),
                true,
                (base, elapsed) -> base * 0.3f + base * elapsed / halfSpan * 0.7f
        );
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) (CarianStyleEnchantments.RECOLLECT_ENCHANTABILITY * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
