package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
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
import pers.roinflam.carianstyle.enchantment.EnchantmentDarkMoon;
import pers.roinflam.carianstyle.enchantment.EnchantmentFireDevoured;
import pers.roinflam.carianstyle.enchantment.EnchantmentFireGivesPower;
import pers.roinflam.carianstyle.enchantment.EnchantmentScarletCorruption;
import pers.roinflam.carianstyle.enchantment.EnchantmentVicDragonThunder;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.util.EntityLivingUtil;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@AutoRegisterEnchantment(
        id = "incision",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.VERY_RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND},
        conflictsWith = {
                EnchantmentScarletCorruption.class,
                EnchantmentFireGivesPower.class,
                EnchantmentFireDevoured.class,
                EnchantmentVicDragonThunder.class,
                EnchantmentDarkMoon.class
        }
)
@EventBusSubscriber
public class EnchantmentIncision extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.incision.desc，描述里的数是写死的

    private static final String VALUE_ID = "incision";

    private static final EnchantmentValues.Handle TRIGGER_HEALTH_RATIO =
            EnchantmentValues.define(VALUE_ID, "trigger_health_ratio",
                    0.75D, 0.0D, 1.0D);

    // 要小于 trigger_health_ratio，不然一触发就把自己扣死
    private static final EnchantmentValues.Handle SELF_COST_RATIO =
            EnchantmentValues.define(VALUE_ID, "self_cost_ratio",
                    0.5D, 0.0D, 0.95D);

    private static final EnchantmentValues.Handle SELF_EFFECT_DURATION =
            EnchantmentValues.define(VALUE_ID, "self_effect_duration",
                    200, 20, 6000);

    private static final EnchantmentValues.Handle HEAL_RATIO =
            EnchantmentValues.define(VALUE_ID, "heal_ratio",
                    0.25D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle HEAL_CAP_RATIO =
            EnchantmentValues.define(VALUE_ID, "heal_cap_ratio",
                    0.25D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle HEMORRHAGE_DURATION =
            EnchantmentValues.define(VALUE_ID, "hemorrhage_duration",
                    30, 1, 1200);

    private static final EnchantmentValues.Handle KILL_HEAL_RATIO =
            EnchantmentValues.define(VALUE_ID, "kill_heal_ratio",
                    0.1D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle KILL_DURATION_BONUS =
            EnchantmentValues.define(VALUE_ID, "kill_duration_bonus",
                    100, 0, 6000);

    public EnchantmentIncision() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onDamageAsAttacker(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();
        LivingEntity victim = ctx.getVictim();

        if (victim == null) {
            return;
        }

        if (ctx.isHolderPlayer()) {
            if (!isJustSwung(ctx.getHolderAsPlayer())) {
                return;
            }
        }

        if (!attacker.hasEffect(CarianStylePotion.INCISION.get())) {
            if (attacker.getHealth() >= attacker.getMaxHealth() * (float) TRIGGER_HEALTH_RATIO.get()) {
                EntityLivingUtil.payHealthCost(attacker, attacker.getMaxHealth() * (float) SELF_COST_RATIO.get());
                if (attacker.isAlive()) {
                    attacker.addEffect(new MobEffectInstance(
                    CarianStylePotion.INCISION.get(), SELF_EFFECT_DURATION.getInt(), 0));
                }
            }
        } else {
            float healAmount = Math.min(ctx.getDamage() * (float) HEAL_RATIO.get(),
                attacker.getMaxHealth() * (float) HEAL_CAP_RATIO.get());
            attacker.heal(healAmount);
            victim.addEffect(new MobEffectInstance(
                CarianStylePotion.HEMORRHAGE.get(), HEMORRHAGE_DURATION.getInt(), 0));
        }
    }

    // order = -1：排在鲜血斩击之前：这里按已损生命回血，鲜血斩击先回的话这里回得少
    @SubscribeEvent(priority = EventPriority.LOWEST, order = -1)
    public static void onLivingDeath(@NotNull LivingDeathEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        if (!(evt.getSource().getDirectEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity killer = (LivingEntity) evt.getSource().getDirectEntity();

        if (!killer.isAlive() || killer.equals(evt.getEntity())) {
            return;
        }

        if (EnchantmentEventHandler.shouldBlockMobTrigger(killer, false)) return;

        ItemStack heldItem = killer.getItemInHand(InteractionHand.MAIN_HAND);
        if (heldItem.isEmpty()) {
            return;
        }

        Enchantment incision = EnchantmentRegistry.getEnchantmentByClass(EnchantmentIncision.class);
        if (incision == null) {
            return;
        }

        int level = EnchantmentHelper.getItemEnchantmentLevel(incision, heldItem);

        if (level <= 0) {
            return;
        }

        MobEffectInstance incisionEffect = killer.getEffect(CarianStylePotion.INCISION.get());
        if (incisionEffect == null) {
            return;
        }

        killer.heal((killer.getMaxHealth() - killer.getHealth()) * (float) KILL_HEAL_RATIO.get());

        int newDuration = Math.min(incisionEffect.getDuration() + KILL_DURATION_BONUS.getInt(),
                    SELF_EFFECT_DURATION.getInt());
        killer.addEffect(new MobEffectInstance(CarianStylePotion.INCISION.get(), newDuration, 0));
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
