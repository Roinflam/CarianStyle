package pers.roinflam.carianstyle.enchantment;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.event.damage.LivingDamageEvent;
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
import pers.roinflam.carianstyle.network.AoeEffectPacket;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.util.AoeHelper;
import pers.roinflam.carianstyle.utils.util.EntityUtil;
import pers.roinflam.carianstyle.visual.effect.CarianStyleEffects;

import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 两层防护都不能削：AOE_GUARD 挡因果律自己的 hurt 级联，触发冷却限 1 秒一次。
// 出过崩服：被 AOE 打到的也穿因果律时会接着累积再触发，叠上反伤和每次攻击都 addModifier 的机制，单 tick 伤害事件爆炸，卡死在 AttributeInstance 的 HashSet.add
@AutoRegisterEnchantment(
        id = "causality_principle",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.ARMOR,
        slots = {EnchantSlot.HEAD, EnchantSlot.CHEST, EnchantSlot.LEGS, EnchantSlot.FEET}
)
@EventBusSubscriber
public class EnchantmentCausalityPrinciple extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.causality_principle.desc，描述里的数是写死的

    private static final String VALUE_ID = "causality_principle";

    private static final EnchantmentValues.Handle MAX_SEARCH_RADIUS =
            EnchantmentValues.define(VALUE_ID, "max_search_radius",
                    10, 1, 64);

    private static final EnchantmentValues.Handle MAX_TARGETS =
            EnchantmentValues.define(VALUE_ID, "max_targets",
                    20, 1, 200);

    private static final EnchantmentValues.Handle TRIGGER_COUNT =
            EnchantmentValues.define(VALUE_ID, "trigger_count",
                    5, 1, 100);

    private static final EnchantmentValues.Handle TRIGGER_COOLDOWN =
            EnchantmentValues.define(VALUE_ID, "trigger_cooldown",
                    20, 0, 1200);

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "damage_per_level",
                    0.75D, 0.0D, 10.0D);


    private static final String COUNTER_KEY = "causality_principle";


    private static final String COOLDOWN_KEY = "causality_principle_cooldown";


    // AOE 打出的二次伤害会再进 onLivingDamage，在入口拦掉。
    // 每个附魔各持一份，因果律的守卫不能挡住学者盾的反伤。
    private static final AoeHelper.ReentrancyGuard AOE_GUARD = new AoeHelper.ReentrancyGuard();

    public EnchantmentCausalityPrinciple() {
        super(EnchantmentCategory.ARMOR, new EquipmentSlot[]{
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
        });
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingDamage(@NotNull LivingDamageEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        if (AOE_GUARD.isActive()) {
            return;
        }

        if (evt.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }

        if (!(evt.getSource().getEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity victim = evt.getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(victim, false)) return;

        Enchantment causalityPrinciple = EnchantmentRegistry.getEnchantmentByClass(EnchantmentCausalityPrinciple.class);
        if (causalityPrinciple == null) {
            return;
        }

        int totalLevel = 0;
        for (ItemStack armor : victim.getArmorSlots()) {
            if (!armor.isEmpty()) {
                totalLevel += EnchantmentHelper.getItemEnchantmentLevel(causalityPrinciple, armor);
            }
        }

        totalLevel = applyLevelLimit(causalityPrinciple, totalLevel, LEVEL_CAP.getInt());

        if (totalLevel <= 0) {
            return;
        }

        final int effectiveLevel = totalLevel;

        int currentCount = EnchantmentDataManager.incrementCounter(COUNTER_KEY, victim.getUUID());

        if (currentCount >= TRIGGER_COUNT.getInt()) {
            // 冷却中计数不清零，冷却一过下次受击立刻触发
            if (EnchantmentDataManager.isOnCooldown(COOLDOWN_KEY, victim.getUUID())) {
                return;
            }

            EnchantmentDataManager.resetCounter(COUNTER_KEY, victim.getUUID());
            EnchantmentDataManager.setCooldown(COOLDOWN_KEY, victim.getUUID(), TRIGGER_COOLDOWN.getInt());

            int searchRadius = Math.min(effectiveLevel * 3, MAX_SEARCH_RADIUS.getInt());

            // 特效半径就用 searchRadius，看到多大就打多大
            if (victim.level() instanceof ServerLevel serverLevel) {
                CarianStyleEffects.causality(
                        serverLevel,
                        victim.getX(), victim.getY() + 0.1, victim.getZ(),
                        searchRadius
                );
            }

            List<LivingEntity> targets = EntityUtil.getNearbyEntities(
                    LivingEntity.class,
                    victim,
                    searchRadius,
                    entity -> !entity.equals(victim)
            );

            float damage = evt.getAmount() * effectiveLevel * (float) DAMAGE_PER_LEVEL.get();

            AOE_GUARD.run(() -> {
                int hitCount = 0;
                for (LivingEntity target : targets) {
                    if (hitCount >= MAX_TARGETS.getInt()) {
                        break;
                    }
                    target.hurt(victim.damageSources().mobAttack(victim), damage);
                    hitCount++;
                }
            });
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((10 + (enchantmentLevel - 1) * 10) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
