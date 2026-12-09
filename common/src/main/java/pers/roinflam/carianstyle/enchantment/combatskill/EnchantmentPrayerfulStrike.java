package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.event.damage.LivingDamageEvent;
import pers.roinflam.carianstyle.event.LivingDeathEvent;
import pers.roinflam.carianstyle.event.PlayerEvent;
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
import pers.roinflam.carianstyle.enchantment.EnchantmentScarletCorruption;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.visual.effect.CarianStyleCombatArtEffects;

import java.util.UUID;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.PlayerTickEvent;

@AutoRegisterEnchantment(
        id = "prayerful_strike",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.VERY_RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND},
        forceTreasure = true,
        conflictsWith = {EnchantmentScarletCorruption.class}
)
@EventBusSubscriber
public class EnchantmentPrayerfulStrike extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.prayerful_strike.desc，描述里的数是写死的

    private static final String VALUE_ID = "prayerful_strike";

    private static final EnchantmentValues.Handle CHARGING_COOLDOWN =
            EnchantmentValues.define(VALUE_ID, "charging_cooldown",
                    160, 1, 12000);

    // 要比 charging_cooldown 短
    private static final EnchantmentValues.Handle NOT_READY_COOLDOWN =
            EnchantmentValues.define(VALUE_ID, "not_ready_cooldown",
                    80, 1, 12000);

    private static final EnchantmentValues.Handle SELF_HEALTH_RATIO =
            EnchantmentValues.define(VALUE_ID, "self_health_ratio",
                    0.025D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle VICTIM_HEALTH_RATIO =
            EnchantmentValues.define(VALUE_ID, "victim_health_ratio",
                    0.075D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle DAMAGE_CAP_RATIO =
            EnchantmentValues.define(VALUE_ID, "damage_cap_ratio",
                    0.1D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle HEAL_DIVISOR =
            EnchantmentValues.define(VALUE_ID, "heal_divisor",
                    2.0D, 0.1D, 100.0D);

    private static final EnchantmentValues.Handle HEAL_CAP_RATIO =
            EnchantmentValues.define(VALUE_ID, "heal_cap_ratio",
                    0.05D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle TICK_INTERVAL =
            EnchantmentValues.define(VALUE_ID, "tick_interval",
                    20, 1, 600);


    private static final UUID MAX_HEALTH_MODIFIER_ID = UUID.fromString("b55a7c8a-df03-bca7-b5ea-ec703b261525");
    private static final String MAX_HEALTH_MODIFIER_NAME = "enchantment.prayerful_strike";
    private static final String CHARGING_COOLDOWN_KEY = "prayerful_strike_charging";
    private static final String NOT_READY_COOLDOWN_KEY = "prayerful_strike_not_ready";

    public EnchantmentPrayerfulStrike() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    // order = -1：排在顶层附魔之前：维克的龙雷会减掉或免掉这一下，战技在它之前结算
    @SubscribeEvent(priority = EventPriority.LOWEST, order = -1)
    public static void onLivingDamage(@NotNull LivingDamageEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        if (!(evt.getSource().getEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity victim = evt.getEntity();
        LivingEntity attacker = (LivingEntity) evt.getSource().getEntity();

        Enchantment prayerfulStrike = EnchantmentRegistry.getEnchantmentByClass(EnchantmentPrayerfulStrike.class);
        if (prayerfulStrike == null) {
            return;
        }

        if (!EnchantmentEventHandler.shouldBlockMobTrigger(attacker, false)) {
            ItemStack attackerHeld = attacker.getItemInHand(InteractionHand.MAIN_HAND);
            if (!attackerHeld.isEmpty()) {
                int level = EnchantmentHelper.getItemEnchantmentLevel(prayerfulStrike, attackerHeld);
                if (level > 0) {
                    handleAttackerLogic(evt, attacker, victim);
                }
            }
        }

        if (EnchantmentEventHandler.shouldBlockMobTrigger(victim, false)) return;

        ItemStack victimHeld = victim.getItemInHand(InteractionHand.MAIN_HAND);
        if (!victimHeld.isEmpty()) {
            int level = EnchantmentHelper.getItemEnchantmentLevel(prayerfulStrike, victimHeld);
            if (level > 0) {
                handleVictimLogic(victim);
            }
        }
    }

    private static void handleAttackerLogic(LivingDamageEvent evt, LivingEntity attacker, LivingEntity victim) {
        UUID uuid = attacker.getUUID();
        boolean inChargingPeriod = EnchantmentDataManager.isOnCooldown(CHARGING_COOLDOWN_KEY, uuid);
        boolean stillWaiting = EnchantmentDataManager.isOnCooldown(NOT_READY_COOLDOWN_KEY, uuid);

        if (inChargingPeriod) {
            if (!stillWaiting) {
                triggerPrayerfulStrike(evt, attacker, victim);
                EnchantmentDataManager.setCooldown(CHARGING_COOLDOWN_KEY, uuid, CHARGING_COOLDOWN.getInt());
                EnchantmentDataManager.setCooldown(NOT_READY_COOLDOWN_KEY, uuid, NOT_READY_COOLDOWN.getInt());
            }
        } else {
            EnchantmentDataManager.setCooldown(CHARGING_COOLDOWN_KEY, uuid, CHARGING_COOLDOWN.getInt());
            EnchantmentDataManager.setCooldown(NOT_READY_COOLDOWN_KEY, uuid, NOT_READY_COOLDOWN.getInt());
        }
    }

    private static void handleVictimLogic(LivingEntity victim) {
        UUID uuid = victim.getUUID();
        boolean inChargingPeriod = EnchantmentDataManager.isOnCooldown(CHARGING_COOLDOWN_KEY, uuid);
        boolean stillWaiting = EnchantmentDataManager.isOnCooldown(NOT_READY_COOLDOWN_KEY, uuid);

        if (inChargingPeriod && !stillWaiting) {
            EnchantmentDataManager.setCooldown(NOT_READY_COOLDOWN_KEY, uuid, NOT_READY_COOLDOWN.getInt());
        } else if (!inChargingPeriod) {
            EnchantmentDataManager.setCooldown(CHARGING_COOLDOWN_KEY, uuid, CHARGING_COOLDOWN.getInt());
            EnchantmentDataManager.setCooldown(NOT_READY_COOLDOWN_KEY, uuid, NOT_READY_COOLDOWN.getInt());
        }
    }

    private static void triggerPrayerfulStrike(LivingDamageEvent evt, LivingEntity attacker, LivingEntity victim) {
        float bonusDamage = Math.min(
                attacker.getMaxHealth() * (float) SELF_HEALTH_RATIO.get()
                        + victim.getHealth() * (float) VICTIM_HEALTH_RATIO.get(),
                victim.getMaxHealth() * (float) DAMAGE_CAP_RATIO.get()
        );
        evt.setAmount(evt.getAmount() + bonusDamage);
        applyMaxHealthBonus(attacker, bonusDamage);
        attacker.heal(bonusDamage);
        playLevelUpSound(attacker, 0);
        victim.playSound(SoundEvents.PLAYER_LEVELUP, 1, 0);

        // 落在攻击者脚下：光降在祈祷的人身上，不在目标身上
        if (attacker.level() instanceof ServerLevel serverLevel) {
            CarianStyleCombatArtEffects.prayerStrike(serverLevel, attacker);
        }
    }

    // 不能走 Player#playSound：它在服务端排除本人（默认由客户端自己播），持有者自己听不到
    private static void playLevelUpSound(LivingEntity holder, float pitch) {
        holder.level().playSound(null, holder.getX(), holder.getY(), holder.getZ(),
                SoundEvents.PLAYER_LEVELUP, holder.getSoundSource(), 1, pitch);
    }

    private static void applyMaxHealthBonus(LivingEntity attacker, float bonusDamage) {
        AttributeInstance attribute = attacker.getAttribute(Attributes.MAX_HEALTH);
        if (attribute == null) {
            return;
        }

        float healthBonus = (float) (bonusDamage / HEAL_DIVISOR.get());
        float maxBonus = attacker.getMaxHealth() * (float) HEAL_CAP_RATIO.get();
        AttributeModifier existing = attribute.getModifier(MAX_HEALTH_MODIFIER_ID);

        // 第一次也受单次上限限制，没有修饰符时按 0 起算
        double currentAmount = existing == null ? 0 : existing.getAmount();
        double newAmount = Math.min(
                currentAmount + Math.min(healthBonus, maxBonus),
                ConfigLoader.prayerfulStrikeMaxHealth
        );
        attribute.removeModifier(MAX_HEALTH_MODIFIER_ID);
        attribute.addPermanentModifier(new AttributeModifier(
                MAX_HEALTH_MODIFIER_ID, MAX_HEALTH_MODIFIER_NAME,
                newAmount, AttributeModifier.Operation.ADDITION
        ));
    }

    @SubscribeEvent
    public static void onPlayerRespawn(@NotNull PlayerEvent.PlayerRespawnEvent evt) {
        if (evt.getEntity().level().isClientSide || evt.isEndConquered()) {
            return;
        }
        AttributeInstance attribute = evt.getEntity().getAttribute(Attributes.MAX_HEALTH);
        if (attribute != null) {
            attribute.removeModifier(MAX_HEALTH_MODIFIER_ID);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(@NotNull LivingDeathEvent evt) {
        UUID uuid = evt.getEntity().getUUID();
        EnchantmentDataManager.clearCooldown(CHARGING_COOLDOWN_KEY, uuid);
        EnchantmentDataManager.clearCooldown(NOT_READY_COOLDOWN_KEY, uuid);
    }

    // order = -1：和同档其它战技一起排在顶层附魔之前，战技之间保持原来的先后
    @SubscribeEvent(order = -1)
    public static void onPlayerTick(@NotNull PlayerTickEvent.Pre evt) {
        if (evt.getEntity().level().isClientSide
                || evt.getEntity().tickCount % TICK_INTERVAL.getInt() != 0) {
            return;
        }
        Player player = evt.getEntity();
        if (!player.isAlive()) {
            return;
        }
        UUID uuid = player.getUUID();
        boolean inChargingPeriod = EnchantmentDataManager.isOnCooldown(CHARGING_COOLDOWN_KEY, uuid);
        boolean stillWaiting = EnchantmentDataManager.isOnCooldown(NOT_READY_COOLDOWN_KEY, uuid);
        if (inChargingPeriod && stillWaiting) {
            playLevelUpSound(player, 3);
        }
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
