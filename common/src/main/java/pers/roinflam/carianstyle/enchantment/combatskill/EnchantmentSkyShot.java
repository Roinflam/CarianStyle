package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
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
import pers.roinflam.carianstyle.visual.effect.CarianStyleCombatArtEffects;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@AutoRegisterEnchantment(
        id = "sky_shot",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.BOW,
        slots = {EnchantSlot.MAINHAND}
)
@EventBusSubscriber
public class EnchantmentSkyShot extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.sky_shot.desc，描述里的数是写死的

    private static final String VALUE_ID = "sky_shot";

    private static final EnchantmentValues.Handle HEIGHT_THRESHOLD =
            EnchantmentValues.define(VALUE_ID, "height_threshold_blocks",
                    5.0D, 0.0D, 128.0D);

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle TARGET_HEALTH_DAMAGE =
            EnchantmentValues.define(VALUE_ID, "target_health_damage",
                    0.1D, 0.0D, 1.0D);

    public EnchantmentSkyShot() {
        super(EnchantmentCategory.BOW, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    // order = -1：排在硬箭之前：这里的箭伤有加法项，和硬箭的乘法先后颠倒伤害不同
    @SubscribeEvent(priority = EventPriority.HIGHEST, order = -1)
    public static void onProjectileImpact_Arrow(@NotNull ProjectileImpactEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        if (!(evt.getProjectile() instanceof AbstractArrow)) {
            return;
        }

        AbstractArrow arrow = (AbstractArrow) evt.getProjectile();

        if (evt.getRayTraceResult().getType() != net.minecraft.world.phys.HitResult.Type.ENTITY) {
            return;
        }

        net.minecraft.world.phys.EntityHitResult entityHit = (net.minecraft.world.phys.EntityHitResult) evt.getRayTraceResult();

        if (arrow.getOwner() == null) {
            return;
        }

        if (!(arrow.getOwner() instanceof LivingEntity)) {
            return;
        }

        if (!(entityHit.getEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity shooter = (LivingEntity) arrow.getOwner();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(shooter, false)) return;

        LivingEntity target = (LivingEntity) entityHit.getEntity();

        ItemStack heldItem = shooter.getItemInHand(InteractionHand.MAIN_HAND);
        if (heldItem.isEmpty()) {
            return;
        }

        Enchantment skyShot = EnchantmentRegistry.getEnchantmentByClass(EnchantmentSkyShot.class);
        if (skyShot == null) {
            return;
        }

        int level = EnchantmentHelper.getItemEnchantmentLevel(skyShot, heldItem);
        if (level <= 0) {
            return;
        }

        int effectiveLevel = level;
        effectiveLevel = applyLevelLimit(skyShot, effectiveLevel, LEVEL_CAP.getInt());

        double heightDifference = target.getY() - shooter.getY();
        if (heightDifference < HEIGHT_THRESHOLD.get()) {
            return;
        }

        double baseDamage = arrow.getBaseDamage();
        double bonusDamage1 = baseDamage * effectiveLevel;
        double bonusDamage2 = target.getHealth() * TARGET_HEALTH_DAMAGE.get();

        arrow.setBaseDamage(baseDamage + bonusDamage1 + bonusDamage2);

        // 放在高度差判定之后：这个演出就是「在空中把它打下来」，普通命中不该有
        if (shooter.level() instanceof ServerLevel serverLevel) {
            CarianStyleCombatArtEffects.skyShot(serverLevel, shooter, target);
        }

        shooter.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1));
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((10 + (enchantmentLevel - 1) * 15) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
