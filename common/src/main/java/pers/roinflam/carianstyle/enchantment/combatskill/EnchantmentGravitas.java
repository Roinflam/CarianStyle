package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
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
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentEventHandler;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.util.EntityUtil;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.PlayerTickEvent;

@AutoRegisterEnchantment(
        id = "gravitas",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.UNCOMMON,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND}
)
@EventBusSubscriber
public class EnchantmentGravitas extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.gravitas.desc，描述里的数是写死的

    private static final String VALUE_ID = "gravitas";

    private static final EnchantmentValues.Handle ACTIVE_SECONDS_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "active_seconds_per_level", 4, 1, 120);

    private static final EnchantmentValues.Handle EFFECT_SECONDS_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "effect_seconds_per_level", 2, 1, 120);

    private static final EnchantmentValues.Handle AMPLIFIER_BASE =
            EnchantmentValues.define(VALUE_ID, "amplifier_base", 10, 1, 127);

    private static final EnchantmentValues.Handle AMPLIFIER_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "amplifier_per_level", 4, 0, 32);

    private static final EnchantmentValues.Handle AURA_AMPLIFIER =
            EnchantmentValues.define(VALUE_ID, "aura_amplifier", 9, 0, 127);


    private static final String GRAVITAS_ACTIVE_KEY = "gravitas_active";

    // 客户端 GravitasDistortionRenderer 也拿它画范围圈，所以用 defineShared 由服务端下发，不然改了半径圈和判定对不上
    public static final EnchantmentValues.Handle FIELD_RADIUS =
            EnchantmentValues.defineShared(VALUE_ID, "field_radius", 12, 1, 64);

    // 不能和别的同步效果撞号：1～3 自定义火焰、4 隐身、5 猩红腐败
    public static final int GRAVITY_FIELD_SERIAL = 6;

    // EnchantmentDataManager 没有到期回调，力场开关的边沿靠这个集合自己判，只在开、关时各同步一次
    private static final Set<UUID> ACTIVE_FIELD_HOLDERS = ConcurrentHashMap.newKeySet();

    public EnchantmentGravitas() {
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

        if (EnchantmentEventHandler.shouldBlockMobTrigger(attacker, false)) return;

        ItemStack heldItem = attacker.getItemInHand(InteractionHand.MAIN_HAND);
        if (heldItem.isEmpty()) {
            return;
        }

        Enchantment gravitas = EnchantmentRegistry.getEnchantmentByClass(EnchantmentGravitas.class);
        if (gravitas == null) {
            return;
        }

        int level = EnchantmentHelper.getItemEnchantmentLevel(gravitas, heldItem);
        level = decayLevel(gravitas, level);

        if (level <= 0) {
            return;
        }

        int activeDuration = level * ACTIVE_SECONDS_PER_LEVEL.getInt() * 20;
        EnchantmentDataManager.setCooldown(GRAVITAS_ACTIVE_KEY, attacker.getUUID(), activeDuration);

        int potionDuration = level * EFFECT_SECONDS_PER_LEVEL.getInt() * 20;
        int potionLevel = AMPLIFIER_BASE.getInt() + level * AMPLIFIER_PER_LEVEL.getInt() - 1;
        victim.addEffect(new MobEffectInstance(
                CarianStylePotion.GRAVITAS.get(),
                potionDuration,
                potionLevel
        ));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(@NotNull LivingDeathEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }
        LivingEntity dead = evt.getEntity();
        EnchantmentDataManager.clearCooldown(GRAVITAS_ACTIVE_KEY, dead.getUUID());
        // 死了马上移除范围圈，不等客户端每 5 秒一次的重同步
        if (ACTIVE_FIELD_HOLDERS.remove(dead.getUUID())) {
            ClientSyncEffectManager.removeEntity(dead, GRAVITY_FIELD_SERIAL);
        }
    }

    // 不发 removeEntity：人已经断开，发不到他自己，别人的客户端在实体移除时会自己清。
    // 不清掉的话下次登录 add 返回 false，范围圈就不出来了。
    @SubscribeEvent
    public static void onPlayerLoggedOut(@NotNull PlayerEvent.PlayerLoggedOutEvent evt) {
        UUID uuid = evt.getEntity().getUUID();
        ACTIVE_FIELD_HOLDERS.remove(uuid);
        EnchantmentDataManager.clearCooldown(GRAVITAS_ACTIVE_KEY, uuid);
    }

    // order = -1：排在回归性原理之前：这里给周围上的重力效果，回归性原理触发时会一并清掉
    @SubscribeEvent(order = -1)
    public static void onPlayerTick(@NotNull PlayerTickEvent.Pre evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        Player holder = evt.getEntity();
        if (!holder.isAlive()) {
            return;
        }

        UUID uuid = holder.getUUID();
        boolean active = EnchantmentDataManager.isOnCooldown(GRAVITAS_ACTIVE_KEY, uuid);

        if (!active) {
            if (ACTIVE_FIELD_HOLDERS.remove(uuid)) {
                ClientSyncEffectManager.removeEntity(holder, GRAVITY_FIELD_SERIAL);
            }
            return;
        }

        if (ACTIVE_FIELD_HOLDERS.add(uuid)) {
            ClientSyncEffectManager.addEntity(holder, GRAVITY_FIELD_SERIAL);
        }

        List<LivingEntity> nearbyEntities = EntityUtil.getNearbyEntities(
                LivingEntity.class,
                holder,
                FIELD_RADIUS.getInt(),
                entity -> !entity.equals(holder)
        );

        for (LivingEntity entity : nearbyEntities) {
            entity.addEffect(new MobEffectInstance(
                    CarianStylePotion.GRAVITAS.get(), 2, AURA_AMPLIFIER.getInt()));
        }
    }

    @Override
    protected boolean checkCompatibility(@NotNull Enchantment ench) {
        if (ench == Enchantments.KNOCKBACK) {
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
