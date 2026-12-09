package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.event.LivingHealEvent;
import pers.roinflam.carianstyle.event.damage.LivingHurtEvent;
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
import pers.roinflam.carianstyle.enchantment.recollect.EnchantmentFullMoon;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.util.DamageSourceUtil;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.PlayerTickEvent;

@AutoRegisterEnchantment(id = "dark_moon", category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.RECOLLECT, rarity = EnchantmentRarity.VERY_RARE, type = EnchantType.WEAPON, slots = {EnchantSlot.MAINHAND}, conflictsWith = {EnchantmentScarletCorruption.class, EnchantmentFireGivesPower.class, EnchantmentFireDevoured.class, EnchantmentVicDragonThunder.class})
@EventBusSubscriber
public class EnchantmentDarkMoon extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.dark_moon.desc，描述里的数是写死的

    private static final String VALUE_ID = "dark_moon";

    private static final EnchantmentValues.Handle REDUCTION =
            EnchantmentValues.define(VALUE_ID, "reduction",
                    0.25D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle REDUCTION_WITH_FULL_MOON =
            EnchantmentValues.define(VALUE_ID, "reduction_with_full_moon",
                    0.375D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle EXTRA_DAMAGE =
            EnchantmentValues.define(VALUE_ID, "extra_damage",
                    0.05D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle EXTRA_DAMAGE_WITH_FULL_MOON =
            EnchantmentValues.define(VALUE_ID, "extra_damage_with_full_moon",
                    0.075D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle NIGHT_VISION_TICKS =
            EnchantmentValues.define(VALUE_ID, "night_vision_ticks",
                    210, 20, 6000);

    public EnchantmentDarkMoon() { super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND}); }

    private static float ratio(boolean hasFullMoon) {
        return (float) (hasFullMoon ? REDUCTION_WITH_FULL_MOON.get() : REDUCTION.get());
    }

    private static boolean hasFullMoonEnchantment(@NotNull LivingEntity entity) {
        Enchantment fullMoon = EnchantmentRegistry.getEnchantmentByClass(EnchantmentFullMoon.class);
        if (fullMoon == null) return false;
        for (ItemStack armor : entity.getArmorSlots()) {
            if (!armor.isEmpty() && EnchantmentHelper.getItemEnchantmentLevel(fullMoon, armor) > 0) return true;
        }
        return false;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingHurt(@NotNull LivingHurtEvent evt) {
        if (evt.getEntity().level().isClientSide || evt.getEntity().level().isDay()) return;
        if (!DamageSourceUtil.isMagicDamage(evt.getSource())) return;
        LivingEntity victim = evt.getEntity();
        Enchantment darkMoon = EnchantmentRegistry.getEnchantmentByClass(EnchantmentDarkMoon.class);
        if (darkMoon == null) return;

        if (!EnchantmentEventHandler.shouldBlockMobTrigger(victim, false)) {
            ItemStack heldItem = victim.getItemInHand(InteractionHand.MAIN_HAND);
            if (!heldItem.isEmpty()) {
                int level = EnchantmentHelper.getItemEnchantmentLevel(darkMoon, heldItem);
                level = applyLevelLimit(darkMoon, level, 10);
                if (level > 0) {
                    boolean hasFullMoon = hasFullMoonEnchantment(victim);
                    evt.setAmount(evt.getAmount() * (1 - ratio(hasFullMoon)));
                }
            }
        }

        if (!(evt.getSource().getDirectEntity() instanceof LivingEntity attacker)) return;

        if (EnchantmentEventHandler.shouldBlockMobTrigger(attacker, false)) return;

        ItemStack heldItem = attacker.getItemInHand(InteractionHand.MAIN_HAND);
        if (heldItem.isEmpty()) return;
        int level = EnchantmentHelper.getItemEnchantmentLevel(darkMoon, heldItem);
        level = applyLevelLimit(darkMoon, level, 10);
        if (level <= 0) return;
        if (!isFullyCharged(attacker)) return;
        boolean hasFullMoon = hasFullMoonEnchantment(attacker);
        float damageBonus = ratio(hasFullMoon);
        evt.setAmount(evt.getAmount() * (1 + damageBonus));
        if (victim instanceof Mob livingVictim && livingVictim.getTarget() != null && livingVictim.getTarget().equals(attacker)) {
            float extraDamage = (float) (hasFullMoon ? EXTRA_DAMAGE_WITH_FULL_MOON.get() : EXTRA_DAMAGE.get());
            evt.setAmount(evt.getAmount() + livingVictim.getHealth() * extraDamage);
            attacker.heal(Math.min(evt.getAmount() * extraDamage, attacker.getMaxHealth() * extraDamage));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingHeal(@NotNull LivingHealEvent evt) {
        if (evt.getEntity().level().isClientSide || evt.getEntity().level().isDay()) return;
        LivingEntity healer = evt.getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(healer, false)) return;

        Enchantment darkMoon = EnchantmentRegistry.getEnchantmentByClass(EnchantmentDarkMoon.class);
        if (darkMoon == null) return;
        ItemStack heldItem = healer.getItemInHand(InteractionHand.MAIN_HAND);
        if (heldItem.isEmpty()) return;
        int level = EnchantmentHelper.getItemEnchantmentLevel(darkMoon, heldItem);
        level = applyLevelLimit(darkMoon, level, 10);
        if (level <= 0) return;
        boolean hasFullMoon = hasFullMoonEnchantment(healer);
        evt.setAmount(evt.getAmount() * (1 + ratio(hasFullMoon)));
    }

    @SubscribeEvent
    public static void onPlayerTick(@NotNull PlayerTickEvent.Pre evt) {
        if (evt.getEntity().level().isClientSide || evt.getEntity().level().isDay()) return;
        Player player = evt.getEntity();
        Enchantment darkMoon = EnchantmentRegistry.getEnchantmentByClass(EnchantmentDarkMoon.class);
        if (darkMoon == null || !player.isAlive()) return;
        // 夜里每玩家每 tick 都跑，直查的话每次都要反序列化一遍主手的附魔 ListTag
        int level = EnchantmentEventHandler.mainHand(player, darkMoon);
        level = applyLevelLimit(darkMoon, level, 10);
        if (level > 0) player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, NIGHT_VISION_TICKS.getInt()));
    }

    @Override public int getMinCost(int l) { return (int)(35 * ConfigLoader.enchantingDifficulty); }
    @Override public int getMaxCost(int l) { return getMinCost(l) + 50; }
}
