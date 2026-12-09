package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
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
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeManager;
import pers.roinflam.carianstyle.dynamicattr.dynamiceffect.DynamicAttributes;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.PlayerTickEvent;

@AutoRegisterEnchantment(
        id = "quickstep",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.UNCOMMON,
        type = EnchantType.ARMOR_FEET,
        slots = {EnchantSlot.FEET}
)
@EventBusSubscriber
public class EnchantmentQuickstep extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.quickstep.desc，描述里的数是写死的

    private static final String VALUE_ID = "quickstep";

    private static final EnchantmentValues.Handle CHECK_INTERVAL_TICKS =
            EnchantmentValues.define(VALUE_ID, "check_interval_ticks",
                    4, 1, 100);

    private static final EnchantmentValues.Handle SPEED_DIVISOR =
            EnchantmentValues.define(VALUE_ID, "speed_divisor",
                    5.0D, 1.0D, 100.0D);

    // 要大于 check_interval_ticks，不然两次结算之间速度会断档，一顿一顿的；调大间隔时这个也跟着调大
    private static final EnchantmentValues.Handle SPEED_DURATION_TICKS =
            EnchantmentValues.define(VALUE_ID, "speed_duration_ticks",
                    6, 1, 200);

    public EnchantmentQuickstep() {
        super(EnchantmentCategory.ARMOR_FEET, new EquipmentSlot[]{EquipmentSlot.FEET});
    }

    // order = -1：排在黑焰仪式、恩惠露滴之前：这里按当前已损生命算加速
    @SubscribeEvent(order = -1)
    public static void onPlayerTick(@NotNull PlayerTickEvent.Pre evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        if (evt.getEntity().tickCount % CHECK_INTERVAL_TICKS.getInt() != 0) {
            return;
        }

        Player player = evt.getEntity();
        if (!player.isAlive()) {
            return;
        }

        Enchantment quickstep = EnchantmentRegistry.getEnchantmentByClass(EnchantmentQuickstep.class);
        if (quickstep == null) {
            return;
        }

        int totalLevel = EnchantmentEventHandler.armorTotal(player, quickstep);
        totalLevel = decayLevel(quickstep, totalLevel);

        if (totalLevel <= 0) {
            return;
        }

        float missingHealthPercent = 1 - player.getHealth() / player.getMaxHealth();
        int speedLevel = (int) (missingHealthPercent * 100 / SPEED_DIVISOR.get() * totalLevel);

        // apply 遇到等级更低的新实例只会给旧的续时，回血后速度就降不下来，这里先摘掉旧的
        if (DynamicAttributeManager.getAmplifier(player, DynamicAttributes.QUICKSTEP_SPEED) > speedLevel - 1) {
            DynamicAttributeManager.remove(player, DynamicAttributes.QUICKSTEP_SPEED);
        }

        if (speedLevel > 0) {
            DynamicAttributeManager.apply(player,
                    DynamicAttributes.QUICKSTEP_SPEED.createInstance(SPEED_DURATION_TICKS.getInt(), speedLevel - 1));
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((25 + (enchantmentLevel - 1) * 30) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
