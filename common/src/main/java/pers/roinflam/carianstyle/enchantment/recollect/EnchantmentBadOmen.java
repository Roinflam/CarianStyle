package pers.roinflam.carianstyle.enchantment.recollect;

import net.minecraft.world.effect.MobEffectInstance;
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
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.util.EntityLivingUtil;

@AutoRegisterEnchantment(
        id = "bad_omen",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.RECOLLECT,
        rarity = EnchantmentRarity.VERY_RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND}
)
public class EnchantmentBadOmen extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.bad_omen.desc，描述里的数是写死的

    private static final String VALUE_ID = "bad_omen";

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle EXTRA_DAMAGE_RATIO =
            EnchantmentValues.define(VALUE_ID, "extra_damage_ratio",
                    0.5D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle DAMAGE_MULTIPLIER =
            EnchantmentValues.define(VALUE_ID, "damage_multiplier",
                    0.5D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle EFFECT_DURATION =
            EnchantmentValues.define(VALUE_ID, "effect_duration",
                    200, 20, 6000);

    public EnchantmentBadOmen() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onHurtAsAttackerLow(@NotNull EnchantmentContext ctx, int level) {
        if (ctx.getDamageSource() != null && ctx.getDamageSource().isCreativePlayer()) {
            return;
        }

        LivingEntity victim = ctx.getVictim();
        if (victim == null) {
            return;
        }

        // 未满蓄力的一下不给追加真伤和凶兆，但目标已有凶兆时「本体伤害折半」照样付，
        // 否则连点反而比满蓄力多吃一份本体伤害
        if (!isFullyCharged(ctx.getHolder())) {
            if (victim.hasEffect(CarianStylePotion.BAD_OMEN.get())) {
                ctx.multiplyDamage((float) DAMAGE_MULTIPLIER.get());
            }
            return;
        }

        int effectiveLevel = level;
        effectiveLevel = capLevel(effectiveLevel, LEVEL_CAP.getInt());

        if (victim.hasEffect(CarianStylePotion.BAD_OMEN.get())) {
            float damage = ctx.getDamage();
            float extraDamage = damage * (float) EXTRA_DAMAGE_RATIO.get();

            if (extraDamage >= victim.getHealth()) {
                EntityLivingUtil.kill(victim, ctx.getDamageSource());
            } else {
                EntityLivingUtil.damageHealthDirectly(victim, extraDamage);
                ctx.multiplyDamage((float) DAMAGE_MULTIPLIER.get());
            }
        }

        victim.addEffect(new MobEffectInstance(CarianStylePotion.BAD_OMEN.get(), EFFECT_DURATION.getInt(), 0));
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
