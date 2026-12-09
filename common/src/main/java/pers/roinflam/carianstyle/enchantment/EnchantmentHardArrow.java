package pers.roinflam.carianstyle.enchantment;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.EntityHitResult;
import pers.roinflam.carianstyle.event.ProjectileImpactEvent;
import pers.roinflam.carianstyle.event.LivingKnockBackEvent;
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
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.util.EntityUtil;
import pers.roinflam.carianstyle.visual.effect.CarianStyleCombatArtEffects;

import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 12 格范围那半边代价的提示在客户端 HardArrowRangeRenderer 里画，只读本地主手，这边不用发包
@AutoRegisterEnchantment(id = "hard_arrow", category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL, rarity = EnchantmentRarity.UNCOMMON, type = EnchantType.BOW, slots = {EnchantSlot.MAINHAND})
@EventBusSubscriber
public class EnchantmentHardArrow extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.hard_arrow.desc，描述里的数是写死的

    private static final String VALUE_ID = "hard_arrow";

    private static final EnchantmentValues.Handle ARROW_DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "arrow_damage_per_level",
                    0.8D, 0.0D, 10.0D);

    private static final EnchantmentValues.Handle MELEE_DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "melee_damage_per_level",
                    0.8D, 0.0D, 10.0D);

    private static final EnchantmentValues.Handle KNOCKBACK_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "knockback_per_level",
                    0.75D, 0.0D, 10.0D);

    private static final EnchantmentValues.Handle AOE_RADIUS =
            EnchantmentValues.define(VALUE_ID, "aoe_radius",
                    12, 1, 64);

    public EnchantmentHardArrow() { super(EnchantmentCategory.BOW, new EquipmentSlot[]{EquipmentSlot.MAINHAND}); }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onProjectileImpact_Arrow(@NotNull ProjectileImpactEvent evt) {
        if (evt.getEntity().level().isClientSide) return;
        if (!(evt.getProjectile() instanceof AbstractArrow arrow)) return;
        if (!(arrow.getOwner() instanceof LivingEntity attacker)) return;

        if (EnchantmentEventHandler.shouldBlockMobTrigger(attacker, false)) return;

        ItemStack heldItem = attacker.getItemInHand(InteractionHand.MAIN_HAND);
        if (heldItem.isEmpty()) return;
        Enchantment hardArrow = EnchantmentRegistry.getEnchantmentByClass(EnchantmentHardArrow.class);
        if (hardArrow == null) return;
        int level = EnchantmentHelper.getItemEnchantmentLevel(hardArrow, heldItem);
        level = applyLevelLimit(hardArrow, level, 10);
        if (level <= 0) return;
        arrow.setBaseDamage(arrow.getBaseDamage()
                + arrow.getBaseDamage() * level * ARROW_DAMAGE_PER_LEVEL.get());

        // 射中方块也加伤，但特效要拿命中的实体当锚点（冲击环沿箭道往后退），所以只在命中实体时播
        if (evt.getRayTraceResult() instanceof EntityHitResult entityHit
                && attacker.level() instanceof ServerLevel serverLevel) {
            // 不能直接用 getBaseDamage()：原版箭的实际伤害是 ceil(速度模长 × baseDamage)（AbstractArrow.onHitEntity），满蓄力强弓速度约 3，直接用会低估到三分之一。
            // 只是估值，没算暴击、护甲和别的加成；演出只要个量级，等伤害结算完再播会比音效和击退慢半拍。
            float estimatedDamage = (float) (arrow.getBaseDamage()
                    * arrow.getDeltaMovement().length());
            CarianStyleCombatArtEffects.hardArrow(serverLevel, attacker,
                    entityHit.getEntity(), estimatedDamage);
        }
    }

    @Override
    protected void onHurtAsVictimHighest(@NotNull EnchantmentContext ctx, int level) {
        if (ctx.getAttacker() == null) return;
        LivingEntity victim = ctx.getHolder();
        List<LivingEntity> entities = EntityUtil.getNearbyEntities(LivingEntity.class, victim, AOE_RADIUS.getInt(), entity -> !entity.equals(victim));
        if (entities.isEmpty()) return;
        ctx.addDamage(ctx.getDamage() * level * (float) MELEE_DAMAGE_PER_LEVEL.get());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingKnockBack(@NotNull LivingKnockBackEvent evt) {
        if (evt.getEntity().level().isClientSide) return;
        LivingEntity victim = evt.getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(victim, false)) return;

        ItemStack heldItem = victim.getItemInHand(InteractionHand.MAIN_HAND);
        if (heldItem.isEmpty()) return;
        Enchantment hardArrow = EnchantmentRegistry.getEnchantmentByClass(EnchantmentHardArrow.class);
        if (hardArrow == null) return;
        int level = EnchantmentHelper.getItemEnchantmentLevel(hardArrow, heldItem);
        level = applyLevelLimit(hardArrow, level, 10);
        if (level <= 0) return;
        List<LivingEntity> entities = EntityUtil.getNearbyEntities(LivingEntity.class, victim, AOE_RADIUS.getInt(), entity -> !entity.equals(victim));
        if (entities.isEmpty()) return;
        evt.setStrength(evt.getStrength() + evt.getStrength() * level * (float) KNOCKBACK_PER_LEVEL.get());
    }

    @Override public int getMinCost(int l) { return (int)((5 + (l - 1) * 10) * ConfigLoader.enchantingDifficulty); }
    @Override public int getMaxCost(int l) { return getMinCost(l) + 50; }
    @Override protected boolean checkCompatibility(@NotNull Enchantment ench) { return super.checkCompatibility(ench) && !ench.equals(Enchantments.POWER_ARROWS); }
}
