package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.event.damage.LivingDamageEvent;
import pers.roinflam.carianstyle.event.LivingHealEvent;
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
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@AutoRegisterEnchantment(id = "eat_shit", category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL, rarity = EnchantmentRarity.UNCOMMON, type = EnchantType.WEAPON, slots = {EnchantSlot.MAINHAND})
@EventBusSubscriber
public class EnchantmentEatShit extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.eat_shit.desc，描述里的数是写死的

    private static final String VALUE_ID = "eat_shit";

    private static final EnchantmentValues.Handle VICTIM_TICKS_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "victim_ticks_per_level",
                    80, 1, 1200);

    private static final EnchantmentValues.Handle SELF_TICKS_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "self_ticks_per_level",
                    30, 1, 1200);

    private static final EnchantmentValues.Handle DAMAGE_MULTIPLIER =
            EnchantmentValues.define(VALUE_ID, "damage_multiplier",
                    0.25D, 0.0D, 5.0D);


    // 公开给 CarianStyleConditionDisplay 的 HUD 读剩余时间：这个减益不是原版药水效果，没有图标，中招的人看不出为什么不回血。
    // 记录打在受击者身上，和受击者自己的装备无关；HUD 那边别复制字面量，改了键名不会跟着改。
    public static final String DEBUFF_KEY = "eat_shit_debuff";

    public EnchantmentEatShit() { super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND}); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDamage(@NotNull LivingDamageEvent evt) {
        if (evt.getEntity().level().isClientSide) return;
        if (!(evt.getSource().getDirectEntity() instanceof LivingEntity attacker)) return;

        if (EnchantmentEventHandler.shouldBlockMobTrigger(attacker, false)) return;

        LivingEntity victim = evt.getEntity();
        Enchantment eatShit = EnchantmentRegistry.getEnchantmentByClass(EnchantmentEatShit.class);
        if (eatShit == null) return;
        ItemStack heldItem = attacker.getItemInHand(InteractionHand.MAIN_HAND);
        if (heldItem.isEmpty()) return;
        int level = EnchantmentHelper.getItemEnchantmentLevel(eatShit, heldItem);
        level = applyLevelLimit(eatShit, level, 10);
        if (level <= 0) return;
        // 要满蓄力：连点会让每一下都挂上反胃和治疗削减
        if (!EnchantmentBase.isFullyCharged(attacker)) return;
        int victimDuration = level * VICTIM_TICKS_PER_LEVEL.getInt();
        victim.addEffect(new MobEffectInstance(MobEffects.CONFUSION, victimDuration));
        attacker.addEffect(new MobEffectInstance(MobEffects.CONFUSION, level * SELF_TICKS_PER_LEVEL.getInt()));
        EnchantmentDataManager.setCooldown(DEBUFF_KEY, victim.getUUID(), victimDuration);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingHeal(@NotNull LivingHealEvent evt) {
        if (evt.getEntity().level().isClientSide) return;

        if (EnchantmentEventHandler.shouldBlockMobTrigger(evt.getEntity(), false)) return;

        if (EnchantmentDataManager.isOnCooldown(DEBUFF_KEY, evt.getEntity().getUUID())) {
            evt.setAmount(evt.getAmount() * (float) DAMAGE_MULTIPLIER.get());
        }
    }

    @Override public int getMinCost(int l) { return (int)((25 + (l - 1) * 2) * ConfigLoader.enchantingDifficulty); }
    @Override public int getMaxCost(int l) { return getMinCost(l) + 50; }
}
