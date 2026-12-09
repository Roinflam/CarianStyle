package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import pers.roinflam.carianstyle.event.damage.LivingHurtEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentEventHandler;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.init.CarianStyleEnchantments;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.util.EntityUtil;

import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.PlayerTickEvent;

@AutoRegisterEnchantment(
        id = "holy_ground",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.RARE,
        customType = "SHIELD",
        slots = {EnchantSlot.MAINHAND, EnchantSlot.OFFHAND}
)
@EventBusSubscriber
public class EnchantmentHolyGround extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.holy_ground.desc，描述里的数是写死的

    private static final String VALUE_ID = "holy_ground";

    private static final EnchantmentValues.Handle DAMAGE_REDUCTION_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "damage_reduction_per_level",
                    0.05D, 0.0D, 0.2D);

    private static final EnchantmentValues.Handle PULSE_INTERVAL_TICKS =
            EnchantmentValues.define(VALUE_ID, "pulse_interval_ticks",
                    60, 5, 1200);

    private static final EnchantmentValues.Handle HEAL_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "heal_per_level",
                    0.015D, 0.0D, 0.5D);

    private static final EnchantmentValues.Handle ABSORPTION_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "absorption_per_level",
                    0.03D, 0.0D, 0.5D);

    public EnchantmentHolyGround() {
        super(CarianStyleEnchantments.getCustomEnchantmentCategory("SHIELD"), new EquipmentSlot[]{
                EquipmentSlot.MAINHAND,
                EquipmentSlot.OFFHAND
        });
    }

    @SubscribeEvent
    public static void onLivingHurt(@NotNull LivingHurtEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        LivingEntity victim = evt.getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(victim, false)) return;

        Enchantment holyGround = EnchantmentRegistry.getEnchantmentByClass(EnchantmentHolyGround.class);
        if (holyGround == null) {
            return;
        }

        List<LivingEntity> nearbyEntities = EntityUtil.getNearbyEntities(
                LivingEntity.class,
                victim,
                16,
                entity -> entity.getClass() == victim.getClass()
        );

        for (LivingEntity entity : nearbyEntities) {
            if (!entity.isUsingItem()) {
                continue;
            }

            ItemStack activeItem = entity.getItemInHand(entity.getUsedItemHand());
            if (activeItem.isEmpty() || !(activeItem.getItem() instanceof ShieldItem)) {
                continue;
            }

            int level = EnchantmentEventHandler.levelInHand(entity, holyGround, entity.getUsedItemHand());
            level = decayLevel(holyGround, level);

            if (level > 0) {
                evt.setAmount(evt.getAmount() - evt.getAmount() * level * (float) DAMAGE_REDUCTION_PER_LEVEL.get());
            }
        }
    }

    // order = -1：排在黑焰仪式之前：这里回血，黑焰仪式按比例扣血，先后颠倒剩下的血不同
    @SubscribeEvent(order = -1)
    public static void onPlayerTick(@NotNull PlayerTickEvent.Pre evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        if (evt.getEntity().tickCount % PULSE_INTERVAL_TICKS.getInt() != 0) {
            return;
        }

        Player holder = evt.getEntity();
        if (!holder.isAlive()) {
            return;
        }

        if (!holder.isUsingItem()) {
            return;
        }

        ItemStack activeItem = holder.getItemInHand(holder.getUsedItemHand());
        if (activeItem.isEmpty() || !(activeItem.getItem() instanceof ShieldItem)) {
            return;
        }

        Enchantment holyGround = EnchantmentRegistry.getEnchantmentByClass(EnchantmentHolyGround.class);
        if (holyGround == null) {
            return;
        }

        int level = EnchantmentEventHandler.levelInHand(holder, holyGround, holder.getUsedItemHand());
        level = decayLevel(holyGround, level);
        if (level <= 0) {
            return;
        }

        List<LivingEntity> nearbyEntities = EntityUtil.getNearbyEntities(
                LivingEntity.class,
                holder,
                16,
                entity -> entity.getClass() == holder.getClass()
        );

        for (LivingEntity entity : nearbyEntities) {
            boolean effectApplied = false;

            if (entity.getHealth() < entity.getMaxHealth()) {
                entity.heal(entity.getMaxHealth() * level * (float) HEAL_PER_LEVEL.get());
                effectApplied = true;
            }

            float maxAbsorption = entity.getMaxHealth() / 3 * level;
            if (entity.getAbsorptionAmount() < maxAbsorption) {
                float newAbsorption = Math.min(
                        entity.getAbsorptionAmount() + entity.getMaxHealth() * level * (float) ABSORPTION_PER_LEVEL.get(),
                        maxAbsorption
                );
                entity.setAbsorptionAmount(newAbsorption);
                effectApplied = true;
            }

            if (effectApplied) {
                entity.playSound(SoundEvents.PLAYER_LEVELUP, 1, 3);
            }
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((20 + (enchantmentLevel - 1) * 15) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
