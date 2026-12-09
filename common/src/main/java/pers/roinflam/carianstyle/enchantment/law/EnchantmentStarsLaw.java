package pers.roinflam.carianstyle.enchantment.law;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.enchantment.EnchantmentFireDevoured;
import pers.roinflam.carianstyle.enchantment.EnchantmentFireGivesPower;
import pers.roinflam.carianstyle.enchantment.EnchantmentScarletCorruption;
import pers.roinflam.carianstyle.enchantment.EnchantmentVicDragonThunder;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.enchantment.recollect.EnchantmentDarkAbandonedChild;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeManager;
import pers.roinflam.carianstyle.dynamicattr.dynamiceffect.DynamicAttributes;
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

@AutoRegisterEnchantment(
        id = "stars_law",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.LAW,
        rarity = EnchantmentRarity.VERY_RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND},
        conflictsWith = {
                EnchantmentScarletCorruption.class,
                EnchantmentFireGivesPower.class,
                EnchantmentFireDevoured.class,
                EnchantmentVicDragonThunder.class
        }
)
public class EnchantmentStarsLaw extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.stars_law.desc，描述里的数是写死的

    private static final String VALUE_ID = "stars_law";

    private static final EnchantmentValues.Handle FROSTBITE_DURATION =
            EnchantmentValues.define(VALUE_ID, "frostbite_duration",
                    200, 20, 6000);

    private static final EnchantmentValues.Handle MAX_FROSTBITE_LEVEL =
            EnchantmentValues.define(VALUE_ID, "max_frostbite_level",
                    10, 1, 127);

    private static final EnchantmentValues.Handle SPEED_BOOST_LEVEL =
            EnchantmentValues.define(VALUE_ID, "speed_boost_level",
                    25, 0, 127);

    private static final EnchantmentValues.Handle DAMAGE_PER_STACK =
            EnchantmentValues.define(VALUE_ID, "damage_per_stack",
                    0.075D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle HEAL_MULTIPLIER =
            EnchantmentValues.define(VALUE_ID, "heal_multiplier",
                    1.5D, 0.0D, 10.0D);


    private static final int RECOLLECT_ENCHANTABILITY = 35;

    public EnchantmentStarsLaw() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onHurtAsAttackerLow(@NotNull EnchantmentContext ctx, int level) {
        if (ctx.isDaytime()) {
            return;
        }

        if (ctx.isHolderPlayer()) {
            if (!isJustSwung(ctx.getHolderAsPlayer())) {
                return;
            }
        }

        LivingEntity victim = ctx.getVictim();
        if (victim == null) {
            return;
        }

        if (victim.hasEffect(CarianStylePotion.FROSTBITE.get())) {
            if (ctx.isMagicDamage()) {
                int frostbiteLevel = victim.getEffect(CarianStylePotion.FROSTBITE.get()).getAmplifier();
                float bonusDamage = ctx.getDamage() * (frostbiteLevel + 1) * (float) DAMAGE_PER_STACK.get();
                ctx.addDamage(bonusDamage);
            }

            // amplifier 从 0 起，上限要减 1
            int currentLevel = victim.getEffect(CarianStylePotion.FROSTBITE.get()).getAmplifier();
            int newLevel = Math.min(currentLevel + 1, MAX_FROSTBITE_LEVEL.getInt() - 1);
            ctx.addPotionToOpponent(CarianStylePotion.FROSTBITE.get(), FROSTBITE_DURATION.getInt(), newLevel);
        } else {
            ctx.addPotionToOpponent(CarianStylePotion.FROSTBITE.get(), FROSTBITE_DURATION.getInt(), 0);
        }
    }

    @Override
    protected void onHurtAsVictim(@NotNull EnchantmentContext ctx, int level) {
        if (ctx.isDaytime()) {
            return;
        }

        if (ctx.isMagicDamage()) {
            return;
        }

        LivingEntity attacker = ctx.getAttacker();
        if (attacker == null) {
            return;
        }

        if (attacker.hasEffect(CarianStylePotion.FROSTBITE.get())) {
            int currentLevel = attacker.getEffect(CarianStylePotion.FROSTBITE.get()).getAmplifier();
            int newLevel = Math.min(currentLevel + 1, MAX_FROSTBITE_LEVEL.getInt() - 1);
            attacker.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    CarianStylePotion.FROSTBITE.get(),
                    FROSTBITE_DURATION.getInt(),
                    newLevel
            ));
        } else {
            attacker.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    CarianStylePotion.FROSTBITE.get(),
                    FROSTBITE_DURATION.getInt(),
                    0
            ));
        }
    }

    @Override
    protected void onHeal(@NotNull EnchantmentContext ctx, int level) {
        if (ctx.isDaytime()) {
            return;
        }

        float currentHeal = ctx.getHealAmount();
        ctx.setHealAmount(currentHeal * (float) HEAL_MULTIPLIER.get());
    }

    @Override
    protected void onPlayerTick(@NotNull EnchantmentContext ctx, int level) {
        if (ctx.isDaytime()) {
            return;
        }

        // createInstance 收的是 amplifier，等级要减 1
        int speedLevel = SPEED_BOOST_LEVEL.getInt();
        if (speedLevel > 0) {
            DynamicAttributeManager.apply(ctx.getHolder(),
                    DynamicAttributes.SPEED_BOOST.createInstance(2, speedLevel - 1));
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) (RECOLLECT_ENCHANTABILITY * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }

    @Override
    protected boolean checkCompatibility(Enchantment ench) {
        if (isRecollectEnchantment(ench) && !isDarkAbandonedChild(ench)) {
            return false;
        }
        return super.checkCompatibility(ench);
    }

    private boolean isRecollectEnchantment(Enchantment ench) {
        return ench.getClass().getPackage().getName().contains("recollect")
                || ench.getClass().getPackage().getName().contains("law");
    }

    private boolean isDarkAbandonedChild(Enchantment ench) {
        return ench instanceof EnchantmentDarkAbandonedChild;
    }
}
