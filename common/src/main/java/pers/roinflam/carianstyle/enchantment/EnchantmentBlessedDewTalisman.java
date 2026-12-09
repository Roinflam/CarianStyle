package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.Enchantments;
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
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.PlayerTickEvent;

@AutoRegisterEnchantment(
        id = "blessed_dew_talisman",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.UNCOMMON,
        type = EnchantType.ARMOR_CHEST,
        slots = {EnchantSlot.CHEST}
)
@EventBusSubscriber
public class EnchantmentBlessedDewTalisman extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.blessed_dew_talisman.desc，描述里的数是写死的

    private static final String VALUE_ID = "blessed_dew_talisman";

    private static final EnchantmentValues.Handle HEAL_INTERVAL =
            EnchantmentValues.define(VALUE_ID, "heal_interval",
                    20, 1, 600);

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle HEAL_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "heal_per_level",
                    0.002D, 0.0D, 1.0D);


    private static final String COUNTER_ID = "blessed_dew_talisman_tick";

    public EnchantmentBlessedDewTalisman() {
        super(EnchantmentCategory.ARMOR_CHEST, new EquipmentSlot[]{EquipmentSlot.CHEST});
    }

    @SubscribeEvent
    public static void onPlayerTick(@NotNull PlayerTickEvent.Pre evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        Player player = evt.getEntity();
        if (!EnchantmentEventHandler.hasTickEnchantments(player)) {
            return;
        }

        int tickCounter = EnchantmentDataManager.incrementCounter(COUNTER_ID, player.getUUID());
        if (tickCounter % HEAL_INTERVAL.getInt() != 0) {
            return;
        }

        if (player.getHealth() >= player.getMaxHealth()) {
            return;
        }

        if (player.getFoodData().needsFood()) {
            return;
        }

        Enchantment blessedDewTalisman = EnchantmentRegistry.getEnchantmentByClass(EnchantmentBlessedDewTalisman.class);
        if (blessedDewTalisman == null) {
            return;
        }

        int totalLevel = EnchantmentEventHandler.armorTotal(player, blessedDewTalisman);

        totalLevel = applyLevelLimit(blessedDewTalisman, totalLevel, LEVEL_CAP.getInt());

        if (totalLevel > 0) {
            float healAmount = player.getMaxHealth() * totalLevel * (float) HEAL_PER_LEVEL.get();
            player.heal(healAmount);
        }
    }

    @Override
    protected boolean checkCompatibility(@NotNull Enchantment ench) {
        if (ench == Enchantments.ALL_DAMAGE_PROTECTION) {
            return false;
        }
        return super.checkCompatibility(ench);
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
