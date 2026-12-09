package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.Enchantments;
import pers.roinflam.carianstyle.event.EntityJoinLevelEvent;
import pers.roinflam.carianstyle.event.PlayerEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.enchantment.EnchantmentBlackFlameBlade;
import pers.roinflam.carianstyle.enchantment.EnchantmentDeathBlade;
import pers.roinflam.carianstyle.enchantment.EnchantmentScarletCorruption;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.visual.effect.CarianStyleEffects;

import java.util.UUID;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 非亡灵的 ×0.2 不看蓄力：在开头按蓄力 return 的话，连点反而躲得掉惩罚
@AutoRegisterEnchantment(
        id = "sacred_blade",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.UNCOMMON,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND},
        conflictsWith = {
                EnchantmentScarletCorruption.class,
                EnchantmentDeathBlade.class,
                EnchantmentBlackFlameBlade.class
        }
)
@EventBusSubscriber
public class EnchantmentSacredBlade extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.sacred_blade.desc，描述里的数是写死的

    private static final String VALUE_ID = "sacred_blade";

    private static final EnchantmentValues.Handle BONUS_DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "bonus_damage_per_level",
                    0.25D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle LIFESTEAL_RATIO =
            EnchantmentValues.define(VALUE_ID, "lifesteal_ratio",
                    0.2D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle LIFESTEAL_CAP_RATIO =
            EnchantmentValues.define(VALUE_ID, "lifesteal_cap_ratio",
                    0.1D, 0.0D, 1.0D);


    // UUID 不能改：旧版本把这个削弱错加在了玩家身上，重生、进世界时按它清掉残留
    private static final UUID ATTACK_DAMAGE_MODIFIER_ID = UUID.fromString("0dada439-4e61-fd5e-44d7-c620fd5a11fb");
    private static final String ATTACK_DAMAGE_MODIFIER_NAME = "enchantment.sacred_blade";

    private static final double PENALTY_STEP_PER_LEVEL = -0.05;

    private static final double PENALTY_FLOOR = -0.99;

    public EnchantmentSacredBlade() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onHurtAsAttacker(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();
        LivingEntity victim = ctx.getVictim();

        if (victim == null) {
            return;
        }

        if (victim.getMobType() == MobType.UNDEAD) {
            float healthRatio = victim.getHealth() / victim.getMaxHealth();
            float bonusDamage = ctx.getDamage() * level * (float) BONUS_DAMAGE_PER_LEVEL.get() * healthRatio;
            ctx.addDamage(bonusDamage);

            // 永久削弱每下固定叠一档、和这一下打多少无关，连点几下就能把亡灵削到底，所以回血和削弱要满蓄力。
            // 增伤按本次伤害成比例，不拦。
            if (isFullyCharged(attacker)) {
                float healAmount = Math.min(bonusDamage * (float) LIFESTEAL_RATIO.get(),
                    attacker.getMaxHealth() * (float) LIFESTEAL_CAP_RATIO.get());
                attacker.heal(healAmount);

                // 削弱的是被砍的亡灵，不是持有者
                applyAttackPenalty(victim, level);
            }

            // 只在亡灵分支里播：打非亡灵是 -80% 伤害，放净化特效会让人以为打出了强力一击
            if (victim.level() instanceof ServerLevel serverLevel) {
                CarianStyleEffects.sacredPurge(serverLevel, victim);
            }
        } else {
            ctx.multiplyDamage(0.2f);
        }
    }

    private void applyAttackPenalty(@NotNull LivingEntity target, int level) {
        AttributeInstance attributeInstance = target.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attributeInstance == null) {
            return;
        }

        double penaltyStep = level * PENALTY_STEP_PER_LEVEL;
        AttributeModifier existing = attributeInstance.getModifier(ATTACK_DAMAGE_MODIFIER_ID);

        if (existing == null) {
            attributeInstance.addPermanentModifier(new AttributeModifier(
                    ATTACK_DAMAGE_MODIFIER_ID,
                    ATTACK_DAMAGE_MODIFIER_NAME,
                    penaltyStep,
                    AttributeModifier.Operation.MULTIPLY_TOTAL
            ));
        } else {
            double newReduction = Math.max(existing.getAmount() + penaltyStep, PENALTY_FLOOR);
            attributeInstance.removeModifier(ATTACK_DAMAGE_MODIFIER_ID);
            attributeInstance.addPermanentModifier(new AttributeModifier(
                    ATTACK_DAMAGE_MODIFIER_ID,
                    ATTACK_DAMAGE_MODIFIER_NAME,
                    newReduction,
                    AttributeModifier.Operation.MULTIPLY_TOTAL
            ));
        }
    }

    // 削弱现在只加在亡灵身上，这里还得留着，清旧版本残留在玩家身上的那份
    @SubscribeEvent
    public static void onPlayerRespawn(@NotNull PlayerEvent.PlayerRespawnEvent evt) {
        if (evt.getEntity().level().isClientSide || evt.isEndConquered()) {
            return;
        }
        removeAttackPenalty(evt.getEntity());
    }

    // 旧版本留在玩家身上的削弱靠这里清，重登一次就恢复；亡灵的削弱也因此在区块重载后就没了
    @SubscribeEvent
    public static void onEntityJoinLevel(@NotNull EntityJoinLevelEvent evt) {
        if (evt.getLevel().isClientSide || !(evt.getEntity() instanceof LivingEntity)) {
            return;
        }
        removeAttackPenalty((LivingEntity) evt.getEntity());
    }

    private static void removeAttackPenalty(@NotNull LivingEntity entity) {
        AttributeInstance attributeInstance = entity.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attributeInstance != null) {
            attributeInstance.removeModifier(ATTACK_DAMAGE_MODIFIER_ID);
        }
    }

    @Override
    protected boolean checkCompatibility(@NotNull Enchantment ench) {
        if (ench == Enchantments.SHARPNESS) {
            return false;
        }
        return super.checkCompatibility(ench);
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((10 + (enchantmentLevel - 1) * 15) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
