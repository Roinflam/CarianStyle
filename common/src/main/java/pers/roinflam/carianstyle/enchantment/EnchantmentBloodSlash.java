package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.event.LivingDeathEvent;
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
import pers.roinflam.carianstyle.enchantment.recollect.EnchantmentTimeReversal;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.source.NewDamageSource;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.util.EntityLivingUtil;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@AutoRegisterEnchantment(id = "blood_slash", category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL, rarity = EnchantmentRarity.RARE, type = EnchantType.WEAPON, slots = {EnchantSlot.MAINHAND}, conflictsWith = {EnchantmentScarletCorruption.class, EnchantmentFireGivesPower.class, EnchantmentFireDevoured.class, EnchantmentVicDragonThunder.class, EnchantmentDarkMoon.class})
@EventBusSubscriber
public class EnchantmentBloodSlash extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.blood_slash.desc，描述里的数是写死的

    private static final String VALUE_ID = "blood_slash";

    private static final EnchantmentValues.Handle BONUS_DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "bonus_damage_per_level",
                    0.05D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle SELF_DAMAGE_RATIO =
            EnchantmentValues.define(VALUE_ID, "self_damage_ratio",
                    0.1D, 0.0D, 0.9D);

    private static final EnchantmentValues.Handle HEAL_PER_LEVEL_WITH_COLLECTION =
            EnchantmentValues.define(VALUE_ID, "heal_per_level_with_collection",
                    0.05D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle HEAL_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "heal_per_level",
                    0.025D, 0.0D, 2.0D);

    public EnchantmentBloodSlash() { super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND}); }

    @Override
    protected void onHurtAsAttackerLow(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();
        LivingEntity victim = ctx.getVictim();
        if (victim == null) return;
        int effectiveLevel = level;
        effectiveLevel = capLevel(effectiveLevel, 10);
        if (!isFullyCharged(ctx.getHolder())) return;
        float bonusDamage = Math.min(
                victim.getHealth() * effectiveLevel * (float) BONUS_DAMAGE_PER_LEVEL.get(),
                victim.getMaxHealth());
        ctx.addDamage(bonusDamage);
        // 回溯无敌期间不付代价
        if ((!(attacker instanceof Player) || !((Player) attacker).isCreative())
                && !EnchantmentTimeReversal.isReversing(attacker)) {
            if (attacker.getHealth() > attacker.getMaxHealth() * SELF_DAMAGE_RATIO.get()) {
                EntityLivingUtil.damageHealthDirectly(attacker,
                    attacker.getMaxHealth() * (float) SELF_DAMAGE_RATIO.get());
            } else {
                EntityLivingUtil.kill(attacker, NewDamageSource.hemorrhage(attacker.level()));
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(@NotNull LivingDeathEvent evt) {
        if (evt.getEntity().level().isClientSide) return;
        if (!(evt.getSource().getDirectEntity() instanceof LivingEntity killer)) return;
        if (!killer.isAlive() || evt.getEntity().equals(killer)) return;

        if (EnchantmentEventHandler.shouldBlockMobTrigger(killer, false)) return;

        ItemStack heldItem = killer.getItemInHand(InteractionHand.MAIN_HAND);
        if (heldItem.isEmpty()) return;
        Enchantment bloodSlash = EnchantmentRegistry.getEnchantmentByClass(EnchantmentBloodSlash.class);
        if (bloodSlash == null) return;
        int level = EnchantmentHelper.getItemEnchantmentLevel(bloodSlash, heldItem);
        level = applyLevelLimit(bloodSlash, level, 10);
        if (level <= 0) return;
        Enchantment bloodCollection = EnchantmentRegistry.getEnchantmentByClass(EnchantmentBloodCollection.class);
        if (bloodCollection != null && EnchantmentHelper.getItemEnchantmentLevel(bloodCollection, heldItem) > 0) {
            killer.heal(killer.getMaxHealth() * level * (float) HEAL_PER_LEVEL_WITH_COLLECTION.get());
        } else {
            killer.heal(killer.getMaxHealth() * level * (float) HEAL_PER_LEVEL.get());
        }
    }

    @Override public int getMinCost(int l) { return (int)((20 + (l - 1) * 10) * ConfigLoader.enchantingDifficulty); }
    @Override public int getMaxCost(int l) { return getMinCost(l) + 50; }
}
