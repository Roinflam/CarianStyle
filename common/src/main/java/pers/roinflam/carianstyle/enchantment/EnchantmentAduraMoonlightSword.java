package pers.roinflam.carianstyle.enchantment;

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
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.util.EntityUtil;

import java.util.ArrayList;
import java.util.List;

@AutoRegisterEnchantment(
        id = "adura_moonlight_sword",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND},
        conflictsWith = {
                EnchantmentEpilepsyFire.class,
                EnchantmentEatShit.class,
                EnchantmentHypnoticSmoke.class,
                EnchantmentFireGivesPower.class,
                EnchantmentFireDevoured.class
        }
)
public class EnchantmentAduraMoonlightSword extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.adura_moonlight_sword.desc，描述里的数是写死的

    private static final String VALUE_ID = "adura_moonlight_sword";

    private static final EnchantmentValues.Handle MAX_SEARCH_RADIUS =
            EnchantmentValues.define(VALUE_ID, "max_search_radius",
                    6, 1, 64);

    private static final EnchantmentValues.Handle MAX_TARGETS =
            EnchantmentValues.define(VALUE_ID, "max_targets",
                    16, 1, 200);

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle FROSTBITE_DURATION =
            EnchantmentValues.define(VALUE_ID, "frostbite_duration",
                    200, 20, 6000);

    private static final EnchantmentValues.Handle FROSTBITE_MAX_AMPLIFIER =
            EnchantmentValues.define(VALUE_ID, "frostbite_max_amplifier",
                    9, 0, 127);

    public EnchantmentAduraMoonlightSword() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onHurtAsAttacker(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();
        LivingEntity victim = ctx.getVictim();

        if (victim == null) {
            return;
        }

        int effectiveLevel = level;
        effectiveLevel = capLevel(effectiveLevel, LEVEL_CAP.getInt());

        if (!isFullyCharged(ctx.getHolder())) {
            return;
        }

        if (ctx.getDamageSource() != null) {
            pers.roinflam.carianstyle.utils.util.DamageSourceUtil.setMagicDamage(ctx.getDamageSource());
        }

        // 封顶：等级直接当半径的话高等级一下扫上百格
        int searchRadius = Math.min(effectiveLevel, MAX_SEARCH_RADIUS.getInt());

        List<LivingEntity> nearbyEntities = EntityUtil.getNearbyEntities(
                LivingEntity.class,
                victim,
                searchRadius,
                entity -> entity.equals(victim) || !isSameKindOrAlly(attacker, entity)
        );

        // 被打的目标排到最前面：下面有命中数量上限，周围怪多时它不能被挤到上限之外，说好了它一定吃冻伤
        nearbyEntities = new ArrayList<>(nearbyEntities);
        if (nearbyEntities.remove(victim)) {
            nearbyEntities.add(0, victim);
        }

        boolean isNight = !attacker.level().isDay();
        int stackIncrease = isNight ? 2 : 1;
        int initialLevel = isNight ? 1 : 0;

        // 封顶：怪扎堆时一刀要给成百上千个实体上效果
        int hitCount = 0;
        for (LivingEntity entity : nearbyEntities) {
            if (hitCount >= MAX_TARGETS.getInt()) {
                break;
            }

            MobEffectInstance existingEffect = entity.getEffect(CarianStylePotion.FROSTBITE.get());

            int newLevel;
            if (existingEffect != null) {
                newLevel = Math.min(existingEffect.getAmplifier() + stackIncrease, FROSTBITE_MAX_AMPLIFIER.getInt());
            } else {
                newLevel = initialLevel;
            }

            entity.addEffect(new MobEffectInstance(CarianStylePotion.FROSTBITE.get(), FROSTBITE_DURATION.getInt(), newLevel));
            hitCount++;
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((30 + (enchantmentLevel - 1) * 10) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
