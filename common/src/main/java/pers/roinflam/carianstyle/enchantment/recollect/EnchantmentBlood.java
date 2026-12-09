package pers.roinflam.carianstyle.enchantment.recollect;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.enchantment.EnchantmentBloodCollection;
import pers.roinflam.carianstyle.enchantment.EnchantmentBloodSlash;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.util.EntityLivingUtil;
import java.util.UUID;

@AutoRegisterEnchantment(id = "blood", category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.RECOLLECT, rarity = EnchantmentRarity.VERY_RARE, type = EnchantType.WEAPON, slots = {EnchantSlot.MAINHAND})
public class EnchantmentBlood extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.blood.desc，描述里的数是写死的

    private static final String VALUE_ID = "blood";

    private static final EnchantmentValues.Handle TRIGGER_ATTACK_COUNT =
            EnchantmentValues.define(VALUE_ID, "trigger_attack_count",
                    2, 1, 50);

    private static final EnchantmentValues.Handle DAMAGE_RATIO =
            EnchantmentValues.define(VALUE_ID, "damage_ratio",
                    0.12D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle HEAL_CAP_RATIO =
            EnchantmentValues.define(VALUE_ID, "heal_cap_ratio",
                    0.18D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle HEMORRHAGE_LEVEL_COMBO =
            EnchantmentValues.define(VALUE_ID, "hemorrhage_level_combo",
                    7, 0, 127);

    private static final EnchantmentValues.Handle HEMORRHAGE_DURATION =
            EnchantmentValues.define(VALUE_ID, "hemorrhage_duration",
                    30, 1, 1200);

    private static final EnchantmentValues.Handle COUNTER_DURATION =
            EnchantmentValues.define(VALUE_ID, "counter_duration",
                    6000, 20, 72000);


    private static final String ATTACK_COUNT_KEY = "blood_attack_count";
    private static final int RECOLLECT_ENCHANTABILITY = 35;
    public EnchantmentBlood() { super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND}); }

    @Override
    protected void onHurtAsAttackerLow(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();
        LivingEntity victim = ctx.getVictim();
        if (victim == null) return;
        if (ctx.isHolderPlayer() && !isJustSwung(ctx.getHolderAsPlayer())) return;
        UUID uuid = attacker.getUUID();
        int attackCount = EnchantmentDataManager.getCounter(ATTACK_COUNT_KEY, uuid);
        if (attackCount >= TRIGGER_ATTACK_COUNT.getInt()) {
            EnchantmentDataManager.resetCounter(ATTACK_COUNT_KEY, uuid);
            float damage = victim.getHealth() * (float) DAMAGE_RATIO.get();
            attacker.heal(Math.min(damage, attacker.getMaxHealth() * (float) HEAL_CAP_RATIO.get()));
            // damage_ratio 允许配到 1 以上，归零时要走死亡，不能停在 0 血
            EntityLivingUtil.damageHealthDirectly(victim, damage, ctx.getDamageSource());
            int hemorrhageLevel = 0;
            ItemStack heldItem = attacker.getItemInHand(InteractionHand.MAIN_HAND);
            Enchantment bloodSlash = EnchantmentRegistry.getEnchantmentByClass(EnchantmentBloodSlash.class);
            Enchantment bloodCollection = EnchantmentRegistry.getEnchantmentByClass(EnchantmentBloodCollection.class);
            if (bloodSlash != null && bloodCollection != null && !heldItem.isEmpty()) {
                if (EnchantmentHelper.getItemEnchantmentLevel(bloodSlash, heldItem) > 0 &&
                    EnchantmentHelper.getItemEnchantmentLevel(bloodCollection, heldItem) > 0) {
                    hemorrhageLevel = HEMORRHAGE_LEVEL_COMBO.getInt();
                }
            }
            victim.addEffect(new MobEffectInstance(CarianStylePotion.HEMORRHAGE.get(), HEMORRHAGE_DURATION.getInt(), hemorrhageLevel));
        } else {
            EnchantmentDataManager.incrementCounter(ATTACK_COUNT_KEY, uuid, COUNTER_DURATION.getInt());
        }
    }

    @Override public int getMinCost(int l) { return (int)(RECOLLECT_ENCHANTABILITY * ConfigLoader.enchantingDifficulty); }
    @Override public int getMaxCost(int l) { return getMinCost(l) + 50; }
}
