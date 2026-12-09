package pers.roinflam.carianstyle.enchantment;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import pers.roinflam.carianstyle.event.EntityJoinLevelEvent;
import pers.roinflam.carianstyle.event.damage.LivingDamageEvent;
import pers.roinflam.carianstyle.event.LivingDeathEvent;
import pers.roinflam.carianstyle.event.LivingHealEvent;
import pers.roinflam.carianstyle.event.damage.LivingHurtEvent;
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
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.platform.Services;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@AutoRegisterEnchantment(
        id = "sacred_order",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.VERY_RARE,
        type = EnchantType.ARMOR,
        slots = {EnchantSlot.HEAD, EnchantSlot.CHEST, EnchantSlot.LEGS, EnchantSlot.FEET}
)
@EventBusSubscriber
public class EnchantmentSacredOrder extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.sacred_order.desc，描述里的数是写死的

    private static final String VALUE_ID = "sacred_order";

    private static final EnchantmentValues.Handle ABSORPTION_CAP_RATIO =
            EnchantmentValues.define(VALUE_ID, "absorption_cap_ratio",
                    3.0D, 0.0D, 20.0D);

    private static final EnchantmentValues.Handle ABSORPTION_PER_KILL =
            EnchantmentValues.define(VALUE_ID, "absorption_per_kill",
                    0.1D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle SHIELDED_DAMAGE_MULTIPLIER =
            EnchantmentValues.define(VALUE_ID, "shielded_damage_multiplier",
                    0.75D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle REFLECT_RATIO =
            EnchantmentValues.define(VALUE_ID, "reflect_ratio",
                    0.05D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle VS_SHIELDED_MULTIPLIER =
            EnchantmentValues.define(VALUE_ID, "vs_shielded_multiplier",
                    1.5D, 0.0D, 10.0D);

    // 不放进 PERSISTED_NBT_TAG：死亡重生后能再领一次，切维度、重新登录不能
    private static final String INITIAL_SHIELD_GIVEN_KEY = "carianstyle_sacred_order_shield_given";

    public EnchantmentSacredOrder() {
        super(EnchantmentCategory.ARMOR, new EquipmentSlot[]{
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(@NotNull LivingDeathEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        if (!(evt.getSource().getEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity killer = (LivingEntity) evt.getSource().getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(killer, false)) return;

        Enchantment sacredOrder = EnchantmentRegistry.getEnchantmentByClass(EnchantmentSacredOrder.class);
        if (sacredOrder == null) {
            return;
        }

        int totalLevel = 0;
        for (ItemStack armor : killer.getArmorSlots()) {
            if (!armor.isEmpty()) {
                totalLevel += EnchantmentHelper.getItemEnchantmentLevel(sacredOrder, armor);
            }
        }

        if (totalLevel <= 0) {
            return;
        }

        if (killer.getAbsorptionAmount() < killer.getMaxHealth() * (float) ABSORPTION_CAP_RATIO.get()) {
            float newAbsorption = Math.min(killer.getMaxHealth() * (float) ABSORPTION_CAP_RATIO.get(),
                    killer.getAbsorptionAmount() + killer.getMaxHealth() * (float) ABSORPTION_PER_KILL.get());
            killer.setAbsorptionAmount(newAbsorption);
        }
    }

    // 要在护甲、吸收盾结算之前改：LivingDamageEvent 发出时吸收盾已经扣完了
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingHurt(@NotNull LivingHurtEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        LivingEntity victim = evt.getEntity();
        if (victim.getAbsorptionAmount() <= 0
                || evt.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)
                || EnchantmentEventHandler.shouldBlockMobTrigger(victim, false)) {
            return;
        }

        Enchantment sacredOrder = EnchantmentRegistry.getEnchantmentByClass(EnchantmentSacredOrder.class);
        if (sacredOrder == null) {
            return;
        }

        int victimLevel = 0;
        for (ItemStack armor : victim.getArmorSlots()) {
            if (!armor.isEmpty()) {
                victimLevel += EnchantmentHelper.getItemEnchantmentLevel(sacredOrder, armor);
            }
        }

        if (victimLevel > 0) {
            evt.setAmount(evt.getAmount() * (float) SHIELDED_DAMAGE_MULTIPLIER.get());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingDamage(@NotNull LivingDamageEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        DamageSource damageSource = evt.getSource();
        LivingEntity victim = evt.getEntity();

        Enchantment sacredOrder = EnchantmentRegistry.getEnchantmentByClass(EnchantmentSacredOrder.class);
        if (sacredOrder == null) {
            return;
        }

        if (!EnchantmentEventHandler.shouldBlockMobTrigger(victim, false)) {
            if (victim.getAbsorptionAmount() > 0) {
                int victimLevel = 0;
                for (ItemStack armor : victim.getArmorSlots()) {
                    if (!armor.isEmpty()) {
                        victimLevel += EnchantmentHelper.getItemEnchantmentLevel(sacredOrder, armor);
                    }
                }

                if (victimLevel > 0 && damageSource.getEntity() instanceof LivingEntity) {
                    LivingEntity attacker = (LivingEntity) damageSource.getEntity();
                    attacker.hurt(attacker.damageSources().magic(), victim.getAbsorptionAmount() * (float) REFLECT_RATIO.get());
                }
            }
        }

        if (damageSource.getEntity() instanceof LivingEntity) {
            LivingEntity attacker = (LivingEntity) damageSource.getEntity();

            if (EnchantmentEventHandler.shouldBlockMobTrigger(attacker, false)) return;

            if (attacker.getAbsorptionAmount() > 0) {
                int attackerLevel = 0;
                for (ItemStack armor : attacker.getArmorSlots()) {
                    if (!armor.isEmpty()) {
                        attackerLevel += EnchantmentHelper.getItemEnchantmentLevel(sacredOrder, armor);
                    }
                }

                if (attackerLevel > 0) {
                    evt.setAmount(evt.getAmount() * (float) VS_SHIELDED_MULTIPLIER.get());
                }
            }
        }
    }

    @SubscribeEvent
    public static void onEntityJoinWorld(@NotNull EntityJoinLevelEvent evt) {
        if (evt.getLevel().isClientSide()) {
            return;
        }

        if (!(evt.getEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity entity = (LivingEntity) evt.getEntity();

        if (entity.getAbsorptionAmount() > 0) {
            return;
        }

        if (EnchantmentEventHandler.shouldBlockMobTrigger(entity, false)) return;

        Enchantment sacredOrder = EnchantmentRegistry.getEnchantmentByClass(EnchantmentSacredOrder.class);
        if (sacredOrder == null) {
            return;
        }

        int totalLevel = 0;
        for (ItemStack armor : entity.getArmorSlots()) {
            if (!armor.isEmpty()) {
                totalLevel += EnchantmentHelper.getItemEnchantmentLevel(sacredOrder, armor);
            }
        }

        if (totalLevel > 0) {
            CompoundTag data = Services.platform().persistentData(entity);
            if (!data.getBoolean(INITIAL_SHIELD_GIVEN_KEY)) {
                data.putBoolean(INITIAL_SHIELD_GIVEN_KEY, true);
                entity.setAbsorptionAmount(entity.getMaxHealth());
            }
        }
    }

    /**
     * 从末地回主世界也会换一个玩家实体，这条命没结束，领盾标记要带过去。
     */
    @SubscribeEvent
    public static void onPlayerClone(@NotNull PlayerEvent.Clone evt) {
        if (!evt.isWasDeath() && Services.platform().persistentData(evt.getOriginal()).getBoolean(INITIAL_SHIELD_GIVEN_KEY)) {
            Services.platform().persistentData(evt.getEntity()).putBoolean(INITIAL_SHIELD_GIVEN_KEY, true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingHeal(@NotNull LivingHealEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        LivingEntity entity = evt.getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(entity, false)) return;

        Enchantment sacredOrder = EnchantmentRegistry.getEnchantmentByClass(EnchantmentSacredOrder.class);
        if (sacredOrder == null) {
            return;
        }

        int totalLevel = 0;
        for (ItemStack armor : entity.getArmorSlots()) {
            if (!armor.isEmpty()) {
                totalLevel += EnchantmentHelper.getItemEnchantmentLevel(sacredOrder, armor);
            }
        }

        if (totalLevel > 0) {
            evt.setCanceled(true);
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

    @Override
    protected boolean checkCompatibility(@NotNull Enchantment ench) {
        return super.checkCompatibility(ench) && !ench.equals(Enchantments.ALL_DAMAGE_PROTECTION);
    }
}
