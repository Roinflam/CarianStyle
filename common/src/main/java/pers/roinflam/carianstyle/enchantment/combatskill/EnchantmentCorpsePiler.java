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
import pers.roinflam.carianstyle.base.enchantment.EnchantmentEventHandler;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.enchantment.EnchantmentDarkMoon;
import pers.roinflam.carianstyle.enchantment.EnchantmentFireDevoured;
import pers.roinflam.carianstyle.enchantment.EnchantmentFireGivesPower;
import pers.roinflam.carianstyle.enchantment.EnchantmentScarletCorruption;
import pers.roinflam.carianstyle.enchantment.EnchantmentVicDragonThunder;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

import java.util.UUID;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@AutoRegisterEnchantment(
        id = "corpse_piler",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND},
        forceTreasure = true,
        conflictsWith = {
                EnchantmentScarletCorruption.class,
                EnchantmentFireGivesPower.class,
                EnchantmentFireDevoured.class,
                EnchantmentVicDragonThunder.class,
                EnchantmentDarkMoon.class
        }
)
@EventBusSubscriber
public class EnchantmentCorpsePiler extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.corpse_piler.desc，描述里的数是写死的

    private static final String VALUE_ID = "corpse_piler";

    private static final EnchantmentValues.Handle DAMAGE_PER_KILL_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "damage_per_kill_per_level",
                    0.01D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle HEAL_PER_KILL_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "heal_per_kill_per_level",
                    0.0005D, 0.0D, 0.1D);

    private static final EnchantmentValues.Handle MAX_KILL_COUNT =
            EnchantmentValues.define(VALUE_ID, "max_kill_count",
                    50, 1, 999);

    private static final EnchantmentValues.Handle COUNT_DURATION_TICKS =
            EnchantmentValues.define(VALUE_ID, "count_duration_ticks",
                    6000, 20, 72000);


    private static final String KILL_COUNT_KEY = "corpse_piler_kills";

    public EnchantmentCorpsePiler() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onDamageAsAttackerHighest(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();

        // 回血按最大生命算、和这一下打多少无关，连点每下都回，所以要满蓄力（增伤一并跳过）
        if (!isFullyCharged(attacker)) {
            return;
        }

        UUID uuid = attacker.getUUID();

        int killCount = EnchantmentDataManager.getCounter(KILL_COUNT_KEY, uuid);
        if (killCount <= 0) {
            return;
        }

        ctx.addDamage(ctx.getDamage() * killCount * level * (float) DAMAGE_PER_KILL_PER_LEVEL.get());
        attacker.heal(attacker.getMaxHealth() * killCount * level * (float) HEAL_PER_KILL_PER_LEVEL.get());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(@NotNull LivingDeathEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        LivingEntity dead = evt.getEntity();

        Enchantment corpsePiler = EnchantmentRegistry.getEnchantmentByClass(EnchantmentCorpsePiler.class);
        if (corpsePiler == null) {
            return;
        }

        if (evt.getSource().getDirectEntity() instanceof LivingEntity) {
            LivingEntity killer = (LivingEntity) evt.getSource().getDirectEntity();

            if (!EnchantmentEventHandler.shouldBlockMobTrigger(killer, false)) {
                ItemStack heldItem = killer.getItemInHand(InteractionHand.MAIN_HAND);
                if (!heldItem.isEmpty()) {
                    int level = EnchantmentHelper.getItemEnchantmentLevel(corpsePiler, heldItem);

                    if (level > 0) {
                        if (killer.level().random.nextBoolean()) {
                            int current = EnchantmentDataManager.getCounter(KILL_COUNT_KEY, killer.getUUID());
                            int newCount = Math.min(current + 1, MAX_KILL_COUNT.getInt());
                            EnchantmentDataManager.setCounter(KILL_COUNT_KEY, killer.getUUID(), newCount, COUNT_DURATION_TICKS.getInt());
                        }
                    }
                }
            }
        }

        int deadCount = EnchantmentDataManager.getCounter(KILL_COUNT_KEY, dead.getUUID());
        if (deadCount > 0) {
            EnchantmentDataManager.setCounter(KILL_COUNT_KEY, dead.getUUID(), deadCount / 2, COUNT_DURATION_TICKS.getInt());
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((35 + (enchantmentLevel - 1) * 15) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
