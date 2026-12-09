package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import pers.roinflam.carianstyle.event.damage.LivingAttackEvent;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentEventHandler;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@AutoRegisterEnchantment(
        id = "golden_vow",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.ARMOR,
        slots = {EnchantSlot.HEAD, EnchantSlot.CHEST, EnchantSlot.LEGS, EnchantSlot.FEET},
        forceTreasure = true
)
@EventBusSubscriber
public class EnchantmentGoldenVow extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.golden_vow.desc，描述里的数是写死的

    private static final String VALUE_ID = "golden_vow";

    private static final EnchantmentValues.Handle VICTIM_LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "victim_level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle ATTACKER_LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "attacker_level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle ATTACKER_AMPLIFIER_CAP =
            EnchantmentValues.define(VALUE_ID, "attacker_amplifier_cap",
                    5, 1, 100);

    // 10 级减免就是 100%，留一级不让它变成完全免伤
    private static final EnchantmentValues.Handle VICTIM_AMPLIFIER_CAP =
            EnchantmentValues.define(VALUE_ID, "victim_amplifier_cap",
                    9, 1, 100);

    private static final EnchantmentValues.Handle DURATION_SECONDS_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "duration_seconds_per_level",
                    2.5D, 0.1D, 120.0D);

    public EnchantmentGoldenVow() {
        super(EnchantmentCategory.ARMOR, new EquipmentSlot[]{
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingAttack(@NotNull LivingAttackEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        DamageSource damageSource = evt.getSource();
        if (!(damageSource.getEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity victim = evt.getEntity();
        LivingEntity attacker = (LivingEntity) damageSource.getEntity();

        Enchantment goldenVow = EnchantmentRegistry.getEnchantmentByClass(EnchantmentGoldenVow.class);
        if (goldenVow == null) {
            return;
        }

        if (!EnchantmentEventHandler.shouldBlockMobTrigger(victim, false)) {
            int victimLevel = 0;
            for (ItemStack armor : victim.getArmorSlots()) {
                if (!armor.isEmpty()) {
                    victimLevel += EnchantmentHelper.getItemEnchantmentLevel(goldenVow, armor);
                }
            }

            victimLevel = applyLevelLimit(goldenVow, victimLevel, VICTIM_LEVEL_CAP.getInt());

            if (victimLevel > 0) {
                victimLevel = Math.min(victimLevel, VICTIM_AMPLIFIER_CAP.getInt());

                int duration = (int) (DURATION_SECONDS_PER_LEVEL.get() * victimLevel * 20);
                victim.addEffect(new MobEffectInstance(
                        CarianStylePotion.GOLDEN_VOW.get(),
                        duration,
                        victimLevel - 1
                ));
            }
        }

        if (EnchantmentEventHandler.shouldBlockMobTrigger(attacker, false)) return;

        int attackerLevel = 0;
        for (ItemStack armor : attacker.getArmorSlots()) {
            if (!armor.isEmpty()) {
                attackerLevel += EnchantmentHelper.getItemEnchantmentLevel(goldenVow, armor);
            }
        }

        attackerLevel = applyLevelLimit(goldenVow, attackerLevel, ATTACKER_LEVEL_CAP.getInt());

        if (attackerLevel > 0) {
            attackerLevel = Math.min(attackerLevel, ATTACKER_AMPLIFIER_CAP.getInt());

            int duration = (int) (DURATION_SECONDS_PER_LEVEL.get() * attackerLevel * 20);
            attacker.addEffect(new MobEffectInstance(
                    CarianStylePotion.GOLDEN_VOW.get(),
                    duration,
                    attackerLevel - 1
            ));
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((35 + (enchantmentLevel - 1) * 25) * ConfigLoader.enchantingDifficulty);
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
