package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import pers.roinflam.carianstyle.event.ProjectileImpactEvent;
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
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.util.EntityLivingUtil;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.LivingTickEvent;

@AutoRegisterEnchantment(
        id = "continuous_shooting",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.VERY_RARE,
        type = EnchantType.BOW,
        slots = {EnchantSlot.MAINHAND}
)
@EventBusSubscriber
public class EnchantmentContinuousShooting extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.continuous_shooting.desc，描述里的数是写死的

    private static final String VALUE_ID = "continuous_shooting";

    private static final EnchantmentValues.Handle ARROW_DAMAGE_MULTIPLIER =
            EnchantmentValues.define(VALUE_ID, "arrow_damage_multiplier",
                    0.5D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle EXTRA_ARROWS =
            EnchantmentValues.define(VALUE_ID, "extra_arrows",
                    4, 1, 32);


    private static volatile Enchantment cachedEnchantment = null;
    private static volatile boolean cacheAttempted = false;

    public EnchantmentContinuousShooting() {
        super(EnchantmentCategory.BOW, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    private static Enchantment getCachedEnchantment() {
        if (!cacheAttempted) {
            cachedEnchantment = EnchantmentRegistry.getEnchantmentByClass(EnchantmentContinuousShooting.class);
            cacheAttempted = true;
        }
        return cachedEnchantment;
    }

    // order = -1：和对空射击一起排在硬箭之前：箭伤倍率的先后不同，伤害和硬箭命中特效的估值都不同
    @SubscribeEvent(priority = EventPriority.HIGHEST, order = -1)
    public static void onProjectileImpact(@NotNull ProjectileImpactEvent evt) {
        if (!(evt.getProjectile() instanceof AbstractArrow arrow)) {
            return;
        }

        if (arrow.level().isClientSide) {
            return;
        }

        HitResult hitResult = evt.getRayTraceResult();
        if (!(hitResult instanceof EntityHitResult)) {
            return;
        }

        if (!(arrow.getOwner() instanceof LivingEntity shooter)) {
            return;
        }

        if (EnchantmentEventHandler.shouldBlockMobTrigger(shooter, false)) return;

        Enchantment continuousShooting = getCachedEnchantment();
        if (continuousShooting == null) {
            return;
        }

        ItemStack heldItem = shooter.getMainHandItem();
        if (heldItem.isEmpty() || !heldItem.isEnchanted()) {
            return;
        }

        int level = EnchantmentHelper.getItemEnchantmentLevel(continuousShooting, heldItem);

        if (level > 0) {
            arrow.setBaseDamage(arrow.getBaseDamage() * ARROW_DAMAGE_MULTIPLIER.get());
        }
    }

    @SubscribeEvent
    public static void onLivingUpdate(@NotNull LivingTickEvent evt) {
        LivingEntity entity = evt.getEntity();

        if (!entity.isUsingItem()) {
            return;
        }

        if (EnchantmentEventHandler.shouldBlockMobTrigger(entity, false)) return;

        ItemStack heldItem = entity.getItemInHand(entity.getUsedItemHand());
        if (heldItem.isEmpty()) {
            return;
        }

        if (!(heldItem.getItem() instanceof BowItem) && !(heldItem.getItem() instanceof CrossbowItem)) {
            return;
        }

        if (!heldItem.isEnchanted()) {
            return;
        }

        Enchantment continuousShooting = getCachedEnchantment();
        if (continuousShooting == null) {
            return;
        }

        int level = EnchantmentHelper.getItemEnchantmentLevel(continuousShooting, heldItem);

        if (level > 0) {
            for (int i = 0; i < EXTRA_ARROWS.getInt(); i++) {
                EntityLivingUtil.updateHeld(entity);
            }
        }
    }

    @Override
    protected boolean checkCompatibility(@NotNull Enchantment ench) {
        if (ench == Enchantments.INFINITY_ARROWS) {
            return false;
        }
        return super.checkCompatibility(ench);
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) (35 * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
