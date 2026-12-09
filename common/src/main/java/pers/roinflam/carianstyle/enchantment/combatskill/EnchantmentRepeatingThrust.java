package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.world.InteractionHand;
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
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

import java.util.UUID;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@AutoRegisterEnchantment(
        id = "repeating_thrust",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.UNCOMMON,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND}
)
@EventBusSubscriber
public class EnchantmentRepeatingThrust extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.repeating_thrust.desc，描述里的数是写死的

    private static final String VALUE_ID = "repeating_thrust";

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle DAMAGE_PER_STACK_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "damage_per_stack_per_level",
                    0.05D, 0.0D, 2.0D);


    private static final String CURRENT_TARGET_KEY = "repeating_thrust_target";
    private static final String STACK_COUNT_KEY = "repeating_thrust_stacks";
    private static final int STACK_DURATION = 200;

    public EnchantmentRepeatingThrust() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onDamageAsAttackerHighest(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();
        LivingEntity victim = ctx.getVictim();

        if (victim == null) {
            return;
        }

        int effectiveLevel = level;
        effectiveLevel = capLevel(effectiveLevel, LEVEL_CAP.getInt());

        UUID attackerUUID = attacker.getUUID();
        UUID victimUUID = victim.getUUID();

        String storedTargetUUID = EnchantmentDataManager.getData(CURRENT_TARGET_KEY, attackerUUID);
        int currentStacks = EnchantmentDataManager.getCounter(STACK_COUNT_KEY, attackerUUID);

        boolean isSameTarget = victimUUID.toString().equals(storedTargetUUID);

        // 叠层和这一下打多少无关，连点能先攒层再一刀兑现，所以加层和增伤要满蓄力。
        // 换目标清层不看蓄力：不然满蓄力打首领、轻点打小怪，首领身上的层数一直保得住。
        if (!isFullyCharged(attacker)) {
            if (!isSameTarget) {
                EnchantmentDataManager.setData(CURRENT_TARGET_KEY, attackerUUID, victimUUID.toString(), STACK_DURATION);
                EnchantmentDataManager.setCounter(STACK_COUNT_KEY, attackerUUID, 0, STACK_DURATION);
            }
            return;
        }

        if (isSameTarget) {
            currentStacks++;
        } else {
            currentStacks = 1;
        }

        EnchantmentDataManager.setData(CURRENT_TARGET_KEY, attackerUUID, victimUUID.toString(), STACK_DURATION);
        EnchantmentDataManager.setCounter(STACK_COUNT_KEY, attackerUUID, currentStacks, STACK_DURATION);

        float damageMultiplier = 1 + (currentStacks * effectiveLevel * (float) DAMAGE_PER_STACK_PER_LEVEL.get());
        ctx.multiplyDamage(damageMultiplier);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(@NotNull LivingDeathEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        LivingEntity dead = evt.getEntity();
        UUID deadUUID = dead.getUUID();

        Enchantment repeatingThrust = EnchantmentRegistry.getEnchantmentByClass(EnchantmentRepeatingThrust.class);
        if (repeatingThrust == null) {
            return;
        }

        if (!(evt.getSource().getEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity attacker = (LivingEntity) evt.getSource().getEntity();

        ItemStack heldItem = attacker.getItemInHand(InteractionHand.MAIN_HAND);
        if (heldItem.isEmpty()) {
            return;
        }

        int level = EnchantmentHelper.getItemEnchantmentLevel(repeatingThrust, heldItem);
        if (level <= 0) {
            return;
        }

        UUID attackerUUID = attacker.getUUID();

        String storedTargetUUID = EnchantmentDataManager.getData(CURRENT_TARGET_KEY, attackerUUID);

        if (deadUUID.toString().equals(storedTargetUUID)) {
            EnchantmentDataManager.removeData(CURRENT_TARGET_KEY, attackerUUID);
            EnchantmentDataManager.resetCounter(STACK_COUNT_KEY, attackerUUID);
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((5 + (enchantmentLevel - 1) * 10) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
