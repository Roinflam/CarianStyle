package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import pers.roinflam.carianstyle.event.EntityJoinLevelEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.helper.AttackCooldownHelper;
import pers.roinflam.carianstyle.utils.helper.task.SynchronizationTask;
import pers.roinflam.carianstyle.utils.java.random.RandomUtil;
import pers.roinflam.carianstyle.visual.effect.CarianStyleCombatArtEffects;

import java.util.UUID;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@AutoRegisterEnchantment(
        id = "unsheathe",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND}
)
@EventBusSubscriber
public class EnchantmentUnsheathe extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.unsheathe.desc，描述里的数是写死的

    private static final String VALUE_ID = "unsheathe";

    private static final EnchantmentValues.Handle BASE_TRIGGER_CHANCE =
            EnchantmentValues.define(VALUE_ID, "base_trigger_chance",
                    1.0D, 0.0D, 100.0D);

    private static final EnchantmentValues.Handle CHANCE_PER_ATTACK =
            EnchantmentValues.define(VALUE_ID, "chance_per_attack",
                    0.5D, 0.0D, 10.0D);

    private static final EnchantmentValues.Handle DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "damage_per_level",
                    3.3D, 0.0D, 50.0D);


    private static final UUID ATTACK_SPEED_MODIFIER_ID = UUID.fromString("a9f7b1c6-4c2d-4f0e-9f2c-3a8b3f7d0a5b");
    private static final String ATTACK_SPEED_MODIFIER_NAME = "enchantment.unsheathe";
    private static final String ATTACK_COUNT_KEY = "unsheathe_attack_count";

    public EnchantmentUnsheathe() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onHurtAsAttacker(@NotNull EnchantmentContext ctx, int level) {
        if (ctx.getDamageSource() != null && "waterfowlDance".equals(ctx.getDamageSource().getMsgId())) {
            return;
        }

        if (!ctx.isHolderPlayer()) {
            return;
        }

        Player player = ctx.getHolderAsPlayer();

        if (!isJustSwung(player)) {
            return;
        }

        // 冷却延后到下一 tick 开头清零：直接清零会让同一下挥击里后面的蓄力判断（如命定之死）全部失效。
        // 同一 tick 只结算一次，横扫副目标、范围伤害的其它目标、主副手都带本附魔时不再各结算一遍。
        if (!AttackCooldownHelper.spendSwing(player)) {
            return;
        }

        int attackCount = EnchantmentDataManager.getCounter(ATTACK_COUNT_KEY, player.getUUID());

        double triggerChance = BASE_TRIGGER_CHANCE.get() + attackCount * CHANCE_PER_ATTACK.get();

        if (RandomUtil.percentageChance(triggerChance)) {
            EnchantmentDataManager.resetCounter(ATTACK_COUNT_KEY, player.getUUID());
            ctx.multiplyDamage(level * (float) DAMAGE_PER_LEVEL.get());
            // 攻速惩罚和清零一样延后到下一 tick：攻速 -75% 会让蓄力立刻降到原来的 1/4，
            // 同一下挥击里排在后面的蓄力判断（命定之死、横扫副目标上的附魔）就全部失效了
            new SynchronizationTask(1) {
                @Override
                public void run() {
                    applyAttackSpeedPenalty(player, level);
                }
            }.start();

            if (player.level() instanceof ServerLevel serverLevel) {
                CarianStyleCombatArtEffects.iaiSlash(serverLevel, player);
            }
        } else {
            EnchantmentDataManager.incrementCounter(ATTACK_COUNT_KEY, player.getUUID(), 12000);
        }
    }

    private void applyAttackSpeedPenalty(@NotNull Player player, int level) {
        AttributeInstance attributeInstance = player.getAttribute(Attributes.ATTACK_SPEED);
        if (attributeInstance == null || attributeInstance.getModifier(ATTACK_SPEED_MODIFIER_ID) != null) {
            return;
        }

        attributeInstance.addPermanentModifier(new AttributeModifier(
                ATTACK_SPEED_MODIFIER_ID,
                ATTACK_SPEED_MODIFIER_NAME,
                -0.75,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        ));

        new SynchronizationTask(level * 66) {
            @Override
            public void run() {
                attributeInstance.removeModifier(ATTACK_SPEED_MODIFIER_ID);
            }
        }.start();
    }

    @SubscribeEvent
    public static void onEntityJoinLevel(@NotNull EntityJoinLevelEvent evt) {
        if (evt.getLevel().isClientSide || !(evt.getEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity entity = (LivingEntity) evt.getEntity();
        AttributeInstance attributeInstance = entity.getAttribute(Attributes.ATTACK_SPEED);
        if (attributeInstance != null) {
            attributeInstance.removeModifier(ATTACK_SPEED_MODIFIER_ID);
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((28 + (enchantmentLevel - 1) * 8) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
