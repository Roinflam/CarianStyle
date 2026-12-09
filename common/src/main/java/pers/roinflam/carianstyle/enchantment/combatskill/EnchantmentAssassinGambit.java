package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.event.damage.LivingHurtEvent;
import pers.roinflam.carianstyle.event.CriticalHitEvent;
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
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeManager;
import pers.roinflam.carianstyle.dynamicattr.dynamiceffect.DynamicAttributes;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@AutoRegisterEnchantment(
        id = "assassin_gambit",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND},
        forceTreasure = true
)
@EventBusSubscriber
public class EnchantmentAssassinGambit extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.assassin_gambit.desc，描述里的数是写死的

    private static final String VALUE_ID = "assassin_gambit";

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "damage_per_level",
                    0.25D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle STEALTH_TICKS_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "stealth_ticks_per_level",
                    20, 1, 400);

    private static final EnchantmentValues.Handle CRIT_MULTIPLIER =
            EnchantmentValues.define(VALUE_ID, "crit_multiplier",
                    2.0D, 1.0D, 20.0D);

    public EnchantmentAssassinGambit() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @SubscribeEvent
    public static void onLivingHurt(@NotNull LivingHurtEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }
        if (!(evt.getSource().getDirectEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity victim = evt.getEntity();
        LivingEntity attacker = (LivingEntity) evt.getSource().getDirectEntity();

        Enchantment assassinGambit = EnchantmentRegistry.getEnchantmentByClass(EnchantmentAssassinGambit.class);
        if (assassinGambit == null) {
            return;
        }

        if (!EnchantmentEventHandler.shouldBlockMobTrigger(attacker, false)) {
            if (DynamicAttributeManager.has(attacker, DynamicAttributes.STEALTH)) {
                ItemStack heldItem = attacker.getItemInHand(InteractionHand.MAIN_HAND);
                if (!heldItem.isEmpty()) {
                    int level = EnchantmentHelper.getItemEnchantmentLevel(assassinGambit, heldItem);
                    level = applyLevelLimit(assassinGambit, level, LEVEL_CAP.getInt());
                    if (level > 0) {
                        DynamicAttributeManager.remove(attacker, DynamicAttributes.STEALTH);
                        evt.setAmount(evt.getAmount() + evt.getAmount() * level * (float) DAMAGE_PER_LEVEL.get());
                    }
                }
            }
        }

        if (EnchantmentEventHandler.shouldBlockMobTrigger(victim, false)) return;

        ItemStack victimHeldItem = victim.getItemInHand(InteractionHand.MAIN_HAND);
        if (!victimHeldItem.isEmpty()) {
            int level = EnchantmentHelper.getItemEnchantmentLevel(assassinGambit, victimHeldItem);
            level = decayLevel(assassinGambit, level);
            if (level > 0) {
                DynamicAttributeManager.apply(victim,
                        DynamicAttributes.STEALTH.createInstance(level * STEALTH_TICKS_PER_LEVEL.getInt()));
            }
        }
    }

    @SubscribeEvent
    public static void onCriticalHit(@NotNull CriticalHitEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }
        if (!evt.isVanillaCritical()) {
            return;
        }
        if (!(evt.getTarget() instanceof LivingEntity)) {
            return;
        }

        Player attacker = evt.getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(attacker, false)) return;

        if (!DynamicAttributeManager.has(attacker, DynamicAttributes.STEALTH)) {
            return;
        }

        ItemStack heldItem = attacker.getItemInHand(InteractionHand.MAIN_HAND);
        if (heldItem.isEmpty()) {
            return;
        }

        Enchantment assassinGambit = EnchantmentRegistry.getEnchantmentByClass(EnchantmentAssassinGambit.class);
        if (assassinGambit == null) {
            return;
        }

        int level = EnchantmentHelper.getItemEnchantmentLevel(assassinGambit, heldItem);
        if (level > 0) {
            DynamicAttributeManager.remove(attacker, DynamicAttributes.STEALTH);
            evt.setDamageMultiplier(evt.getDamageMultiplier() * (float) CRIT_MULTIPLIER.get());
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
