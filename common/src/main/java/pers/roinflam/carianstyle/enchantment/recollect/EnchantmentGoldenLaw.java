package pers.roinflam.carianstyle.enchantment.recollect;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.event.damage.LivingAttackEvent;
import pers.roinflam.carianstyle.event.damage.LivingHurtEvent;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentEventHandler;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.visual.effect.CarianStyleCombatArtEffects;

import java.util.UUID;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 律法碑特效只在免疫生效时放：增伤、减伤每次交火都在生效，加了会一直闪；免疫被取消的伤害看着和没打中一样，最需要反馈
@AutoRegisterEnchantment(id = "golden_law", category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.RECOLLECT, rarity = EnchantmentRarity.VERY_RARE, type = EnchantType.WEAPON, slots = {EnchantSlot.MAINHAND})
@EventBusSubscriber
public class EnchantmentGoldenLaw extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.golden_law.desc，描述里的数是写死的

    private static final String VALUE_ID = "golden_law";

    private static final EnchantmentValues.Handle BASE_BONUS =
            EnchantmentValues.define(VALUE_ID, "base_bonus",
                    0.15D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle MISSING_HEALTH_BONUS =
            EnchantmentValues.define(VALUE_ID, "missing_health_bonus",
                    0.45D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle DAMAGE_MULTIPLIER =
            EnchantmentValues.define(VALUE_ID, "damage_multiplier",
                    0.85D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle IMMUNITY_THRESHOLD =
            EnchantmentValues.define(VALUE_ID, "immunity_threshold",
                    0.15D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle IMMUNITY_COOLDOWN =
            EnchantmentValues.define(VALUE_ID, "immunity_cooldown",
                    100, 1, 12000);


    private static final String IMMUNITY_COOLDOWN_KEY = "golden_law_immunity";
    private static final int RECOLLECT_ENCHANTABILITY = 35;
    public EnchantmentGoldenLaw() { super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND}); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingHurt(@NotNull LivingHurtEvent evt) {
        if (evt.getEntity().level().isClientSide || evt.getSource().isCreativePlayer()) return;
        Enchantment goldenLaw = EnchantmentRegistry.getEnchantmentByClass(EnchantmentGoldenLaw.class);
        if (goldenLaw == null) return;

        if (evt.getSource().getDirectEntity() instanceof LivingEntity attacker) {
            if (!EnchantmentEventHandler.shouldBlockMobTrigger(attacker, false)) {
                ItemStack heldItem = attacker.getItemInHand(InteractionHand.MAIN_HAND);
                if (!heldItem.isEmpty()) {
                    int level = EnchantmentHelper.getItemEnchantmentLevel(goldenLaw, heldItem);
                    if (level > 0) {
                        float healthRatio = attacker.getHealth() / attacker.getMaxHealth();
                        evt.setAmount(evt.getAmount()
                    + evt.getAmount() * (float) BASE_BONUS.get()
                    + evt.getAmount() * (float) MISSING_HEALTH_BONUS.get() * (1 - healthRatio));
                    }
                }
            }
        }

        LivingEntity victim = evt.getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(victim, false)) return;

        ItemStack heldItem = victim.getItemInHand(InteractionHand.MAIN_HAND);
        if (!heldItem.isEmpty()) {
            int level = EnchantmentHelper.getItemEnchantmentLevel(goldenLaw, heldItem);
            if (level > 0) evt.setAmount(evt.getAmount() * (float) DAMAGE_MULTIPLIER.get());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingAttack(@NotNull LivingAttackEvent evt) {
        if (evt.getEntity().level().isClientSide || evt.getSource().isCreativePlayer()) return;
        LivingEntity holder = evt.getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(holder, false)) return;

        UUID uuid = holder.getUUID();
        ItemStack mainHand = holder.getMainHandItem();
        if (mainHand.isEmpty()) return;
        Enchantment goldenLaw = EnchantmentRegistry.getEnchantmentByClass(EnchantmentGoldenLaw.class);
        if (goldenLaw == null) return;
        int level = EnchantmentHelper.getItemEnchantmentLevel(goldenLaw, mainHand);
        if (level <= 0) return;
        if (evt.getAmount() <= holder.getHealth() * IMMUNITY_THRESHOLD.get()) {
            evt.setCanceled(true);
            emitLawTablet(holder, evt.getSource().getDirectEntity());
            return;
        }
        if (!EnchantmentDataManager.isOnCooldown(IMMUNITY_COOLDOWN_KEY, uuid)) {
            evt.setCanceled(true);
            EnchantmentDataManager.setCooldown(IMMUNITY_COOLDOWN_KEY, uuid, IMMUNITY_COOLDOWN.getInt());
            emitLawTablet(holder, evt.getSource().getDirectEntity());
        }
    }

    private static void emitLawTablet(@NotNull LivingEntity holder, @Nullable Entity source) {
        if (!(holder.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (source != null) {
            CarianStyleCombatArtEffects.goldenLaw(serverLevel, holder, source);
        } else {
            CarianStyleCombatArtEffects.goldenLaw(serverLevel, holder);
        }
    }

    @Override protected boolean checkCompatibility(Enchantment ench) {
        if (ench.getClass().getPackage().getName().contains("law") && !ench.equals(this)) return false;
        return super.checkCompatibility(ench);
    }

    @Override public int getMinCost(int l) { return (int)(RECOLLECT_ENCHANTABILITY * ConfigLoader.enchantingDifficulty); }
    @Override public int getMaxCost(int l) { return getMinCost(l) + 50; }
}
