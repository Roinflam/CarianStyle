package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.damagesource.DamageSource;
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
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeInstance;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeManager;
import pers.roinflam.carianstyle.dynamicattr.ClientSyncEffectHelper;
import pers.roinflam.carianstyle.dynamicattr.dynamiceffect.DynamicAttributes;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.helper.dot.DamageOverTimeManager;
import pers.roinflam.carianstyle.utils.util.BossUtil;

// 数值照原作黑刀战技「死亡刀刃」：最大生命 -10%、5 秒持续掉血。持续伤害取本次伤害的一半，目标是 BOSS 时再减半。
@AutoRegisterEnchantment(
        id = "death_blade",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.VERY_RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND},
        forceTreasure = true
)
public class EnchantmentDeathBlade extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.death_blade.desc，描述里的数是写死的

    private static final String VALUE_ID = "death_blade";

    private static final EnchantmentValues.Handle DOT_DURATION =
            EnchantmentValues.define(VALUE_ID, "dot_duration",
                    100, 1, 1200);

    private static final EnchantmentValues.Handle DOT_DELAY =
            EnchantmentValues.define(VALUE_ID, "dot_delay",
                    1, 0, 200);

    private static final EnchantmentValues.Handle DOT_RATIO =
            EnchantmentValues.define(VALUE_ID, "dot_ratio",
                    0.5D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle MAX_HEALTH_REDUCTION =
            EnchantmentValues.define(VALUE_ID, "max_health_reduction",
                    0.1D, 0.0D, 0.9D);

    private static final EnchantmentValues.Handle BOSS_MULTIPLIER =
            EnchantmentValues.define(VALUE_ID, "boss_multiplier",
                    0.5D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle DIRECT_MULTIPLIER =
            EnchantmentValues.define(VALUE_ID, "direct_multiplier",
                    0.5D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle BURNING_SECONDS =
            EnchantmentValues.define(VALUE_ID, "burning_seconds",
                    5, 1, 120);

    // 原作命定之死、死亡刀刃都是 45 秒
    private static final EnchantmentValues.Handle DOOM_SECONDS =
            EnchantmentValues.define(VALUE_ID, "doom_seconds",
                    45, 1, 120);

    public EnchantmentDeathBlade() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onHurtAsAttackerLowest(@NotNull EnchantmentContext ctx, int level) {
        DamageSource damageSource = ctx.getDamageSource();

        if (damageSource == null || "deathBlade".equals(damageSource.getMsgId()) ||
                damageSource.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }

        if (ctx.getVictim() == null) {
            return;
        }

        // 要满蓄力：最大生命降低和这一下打多少无关，连点能飞快给一群目标挂上。
        // 没蓄满照样付即时伤害折半的代价，不然连点（×1.0）比满蓄力（×0.5 + 持续伤害）收残血还划算
        if (!isFullyCharged(ctx.getHolder())) {
            ctx.multiplyDamage((float) DIRECT_MULTIPLIER.get());
            return;
        }

        float multiplier = BossUtil.isBoss(ctx.getVictim()) ? (float) BOSS_MULTIPLIER.get() : 1.0F;

        // 按折半之前的伤害算，要放在 multiplyDamage 前面
        float damagePerTick = ctx.getDamage() * (float) DOT_RATIO.get() * multiplier / DOT_DURATION.getInt();

        ctx.multiplyDamage((float) DIRECT_MULTIPLIER.get());

        DynamicAttributeManager.apply(ctx.getVictim(),
                DynamicAttributes.DOOMED_DEATH_BURNING.createInstance(BURNING_SECONDS.getInt() * 20 + 5, 0));
        ClientSyncEffectHelper.onAttributeApplied(ctx.getVictim(), DynamicAttributes.DOOMED_DEATH_BURNING);

        DynamicAttributeInstance doom = DynamicAttributes.doomedDeath(
                DOOM_SECONDS.getInt() * 20 + 5, MAX_HEALTH_REDUCTION.get());
        if (doom != null) {
            DynamicAttributeManager.apply(ctx.getVictim(), doom);
        }

        DamageOverTimeManager.applyBurning(
                VALUE_ID, ctx.getHolder(), ctx.getVictim(),
                damagePerTick,
                DOT_DURATION.getInt(),
                DOT_DELAY.getInt(),
                damageSource,
                null
        );
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) (50 * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
