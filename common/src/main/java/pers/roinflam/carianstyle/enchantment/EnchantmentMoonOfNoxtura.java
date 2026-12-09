package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.LivingEntity;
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
import pers.roinflam.carianstyle.enchantment.dead.EnchantmentAncientDragonLightning;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.java.random.RandomUtil;
import pers.roinflam.carianstyle.utils.util.EntityUtil;
import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.PlayerTickEvent;

@AutoRegisterEnchantment(id = "moon_of_noxtura", category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL, rarity = EnchantmentRarity.VERY_RARE, type = EnchantType.ARMOR, slots = {EnchantSlot.HEAD, EnchantSlot.CHEST, EnchantSlot.LEGS, EnchantSlot.FEET}, conflictsWith = {EnchantmentHealingByFire.class, EnchantmentShelterOfFire.class, EnchantmentPreciseLightning.class, EnchantmentAncientDragonLightning.class}, forceTreasure = true)
@EventBusSubscriber
public class EnchantmentMoonOfNoxtura extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.moon_of_noxtura.desc，描述里的数是写死的

    private static final String VALUE_ID = "moon_of_noxtura";

    private static final EnchantmentValues.Handle TICK_INTERVAL =
            EnchantmentValues.define(VALUE_ID, "tick_interval",
                    20, 1, 600);

    private static final EnchantmentValues.Handle TRIGGER_CHANCE =
            EnchantmentValues.define(VALUE_ID, "trigger_chance",
                    2.5D, 0.0D, 100.0D);

    private static final EnchantmentValues.Handle SEARCH_RADIUS =
            EnchantmentValues.define(VALUE_ID, "search_radius",
                    32, 1, 64);

    public EnchantmentMoonOfNoxtura() { super(EnchantmentCategory.ARMOR, new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}); }

    @SubscribeEvent
    public static void onPlayerTick(@NotNull PlayerTickEvent.Pre evt) {
        if (evt.getEntity().level().isClientSide) return;
        if (evt.getEntity().tickCount % TICK_INTERVAL.getInt() != 0) return;
        if (evt.getEntity().level().isDay()) return;

        Player player = evt.getEntity();
        if (!player.isAlive()) return;

        Enchantment moonOfNoxtura = EnchantmentRegistry.getEnchantmentByClass(EnchantmentMoonOfNoxtura.class);
        if (moonOfNoxtura == null) return;

        int totalLevel = EnchantmentEventHandler.armorTotal(player, moonOfNoxtura);
        totalLevel = applyLevelLimit(moonOfNoxtura, totalLevel, 10);
        if (totalLevel <= 0) return;

        if (!RandomUtil.percentageChance(TRIGGER_CHANCE.get())) return;

        List<Mob> nearbyMobs = EntityUtil.getNearbyEntities(Mob.class, player, SEARCH_RADIUS.getInt(), mob -> {
            LivingEntity target = mob.getTarget();
            return target != null && target.equals(player);
        });

        for (Mob mob : nearbyMobs) {
            double distance = mob.distanceTo(player);
            List<LivingEntity> alternatives = EntityUtil.getNearbyEntities(
                LivingEntity.class, mob, (int) distance,
                e -> e.getClass() != mob.getClass() && mob.hasLineOfSight(e) && !e.equals(mob) && !e.equals(player)
            );
            if (!alternatives.isEmpty()) {
                mob.setTarget(alternatives.get(RandomUtil.getInt(0, alternatives.size() - 1)));
            }
        }
    }

    @Override public int getMinCost(int l) { return (int)(35 * ConfigLoader.enchantingDifficulty); }
    @Override public int getMaxCost(int l) { return getMinCost(l) + 50; }
}
