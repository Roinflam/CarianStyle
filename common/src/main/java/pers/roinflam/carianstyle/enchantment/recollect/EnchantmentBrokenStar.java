package pers.roinflam.carianstyle.enchantment.recollect;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.event.damage.LivingHurtEvent;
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
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 不做世界特效：减伤档画在世界里等于告诉对手自己残血，攻守两档由 CarianStyleCombatStateDisplay 常驻显示
// 恰好半血算攻势（攻 >=、守 <），和语言文件「＞50% / ＜50%」略有出入，照字面写会有两档都不生效的死区
@AutoRegisterEnchantment(id = "broken_star", category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.RECOLLECT, rarity = EnchantmentRarity.VERY_RARE, type = EnchantType.WEAPON, slots = {EnchantSlot.MAINHAND})
@EventBusSubscriber
public class EnchantmentBrokenStar extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.broken_star.desc，描述里的数是写死的

    private static final String VALUE_ID = "broken_star";

    private static final EnchantmentValues.Handle HEALTH_THRESHOLD =
            EnchantmentValues.define(VALUE_ID, "health_threshold",
                    0.5D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle ATTACK_MULTIPLIER_NIGHT =
            EnchantmentValues.define(VALUE_ID, "attack_multiplier_night",
                    2.0D, 0.0D, 10.0D);

    private static final EnchantmentValues.Handle ATTACK_MULTIPLIER_DAY =
            EnchantmentValues.define(VALUE_ID, "attack_multiplier_day",
                    1.5D, 0.0D, 10.0D);

    private static final EnchantmentValues.Handle DEFENSE_MULTIPLIER_NIGHT =
            EnchantmentValues.define(VALUE_ID, "defense_multiplier_night",
                    0.5D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle DEFENSE_MULTIPLIER_DAY =
            EnchantmentValues.define(VALUE_ID, "defense_multiplier_day",
                    0.75D, 0.0D, 2.0D);


    private static final int RECOLLECT_ENCHANTABILITY = 35;
    public EnchantmentBrokenStar() { super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND}); }

    @SubscribeEvent
    public static void onLivingHurt(@NotNull LivingHurtEvent evt) {
        if (evt.getEntity().level().isClientSide) return;
        Enchantment brokenStar = EnchantmentRegistry.getEnchantmentByClass(EnchantmentBrokenStar.class);
        if (brokenStar == null) return;

        if (evt.getSource().getDirectEntity() instanceof LivingEntity attacker) {
            if (!EnchantmentEventHandler.shouldBlockMobTrigger(attacker, false)) {
                ItemStack heldItem = attacker.getItemInHand(InteractionHand.MAIN_HAND);
                if (!heldItem.isEmpty()) {
                    int level = EnchantmentHelper.getItemEnchantmentLevel(brokenStar, heldItem);
                    level = applyLevelLimit(brokenStar, level, 10);
                    if (level > 0 && attacker.getHealth() >= attacker.getMaxHealth() * (float) HEALTH_THRESHOLD.get()) {
                        evt.setAmount(evt.getAmount() * (float) (!attacker.level().isDay()
                    ? ATTACK_MULTIPLIER_NIGHT.get() : ATTACK_MULTIPLIER_DAY.get()));
                    }
                }
            }
        }

        if (!evt.getSource().isCreativePlayer()) {
            LivingEntity victim = evt.getEntity();

            if (EnchantmentEventHandler.shouldBlockMobTrigger(victim, false)) return;

            ItemStack heldItem = victim.getItemInHand(InteractionHand.MAIN_HAND);
            if (!heldItem.isEmpty()) {
                int level = EnchantmentHelper.getItemEnchantmentLevel(brokenStar, heldItem);
                // 减伤现在不随等级变，这行暂时不影响结果；留着免得以后做成随等级递增时绕过 levelLimit
                level = applyLevelLimit(brokenStar, level, 10);
                // 严格小于，和攻击者分支的 >= 互补，恰好半血时只算攻势
                if (level > 0 && victim.getHealth() < victim.getMaxHealth() * (float) HEALTH_THRESHOLD.get()) {
                    // 夜晚减伤翻倍，照语言文件的描述，昼夜方向和攻击者分支一致
                    evt.setAmount(evt.getAmount() * (float) (!victim.level().isDay()
                    ? DEFENSE_MULTIPLIER_NIGHT.get() : DEFENSE_MULTIPLIER_DAY.get()));
                }
            }
        }
    }

    @Override public int getMinCost(int l) { return (int)(RECOLLECT_ENCHANTABILITY * ConfigLoader.enchantingDifficulty); }
    @Override public int getMaxCost(int l) { return getMinCost(l) + 50; }
}
