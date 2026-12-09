package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.event.damage.LivingAttackEvent;
import pers.roinflam.carianstyle.event.damage.LivingHurtEvent;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentEventHandler;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.init.CarianStyleEnchantments;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.visual.effect.CarianStyleCombatArtEffects;

import java.util.UUID;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@AutoRegisterEnchantment(
        id = "parry",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.UNCOMMON,
        // 和构造函数里的类型保持一致，别写成 BREAKABLE（镐、斧、锹都能附上）
        customType = "SHIELD",
        slots = {EnchantSlot.MAINHAND, EnchantSlot.OFFHAND}
)
@EventBusSubscriber
public class EnchantmentParry extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.parry.desc，描述里的数是写死的

    private static final String VALUE_ID = "parry";

    private static final EnchantmentValues.Handle WINDOW_TICKS =
            EnchantmentValues.define(VALUE_ID, "window_ticks",
                    10, 1, 200);

    private static final EnchantmentValues.Handle BONUS_DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "bonus_damage_per_level",
                    0.25D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle COOLDOWN_TICKS =
            EnchantmentValues.define(VALUE_ID, "cooldown_ticks",
                    40, 0, 2400);


    private static final String PARRY_LEVEL_KEY = "parry_level";
    private static final String PARRY_COOLDOWN_KEY = "parry_cooldown";

    public EnchantmentParry() {
        super(CarianStyleEnchantments.getCustomEnchantmentCategory("SHIELD"), new EquipmentSlot[]{
                EquipmentSlot.MAINHAND,
                EquipmentSlot.OFFHAND
        });
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingAttack(@NotNull LivingAttackEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        if (!(evt.getSource().getDirectEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity holder = evt.getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(holder, false)) return;

        UUID uuid = holder.getUUID();

        if (!holder.isUsingItem()) {
            return;
        }

        ItemStack activeItem = holder.getUseItem();
        if (activeItem.isEmpty() || !(activeItem.getItem() instanceof ShieldItem)) {
            return;
        }

        Enchantment parry = EnchantmentRegistry.getEnchantmentByClass(EnchantmentParry.class);
        if (parry == null) {
            return;
        }

        int level = EnchantmentHelper.getItemEnchantmentLevel(parry, activeItem);
        level = decayLevel(parry, level);
        if (level <= 0) {
            return;
        }

        if (EnchantmentDataManager.isOnCooldown(PARRY_COOLDOWN_KEY, uuid)) {
            return;
        }

        if (EnchantmentDataManager.hasData(PARRY_LEVEL_KEY, uuid)) {
            return;
        }

        LivingEntity attacker = (LivingEntity) evt.getSource().getDirectEntity();
        if (!isAttackFromFront(holder, attacker)) {
            return;
        }

        EnchantmentDataManager.setData(PARRY_LEVEL_KEY, uuid, level, WINDOW_TICKS.getInt());

        // 特效时长写死在 CombatArtEffectManager.PARRY_WINDOW_DURATION_MS（500ms，即默认的 10 tick），
        // 改 window_ticks 默认值要同步改那个常量，不然准星收完和窗口关闭对不上。
        if (holder.level() instanceof ServerLevel serverLevel) {
            CarianStyleCombatArtEffects.parryWindow(serverLevel, holder);
        }
    }

    // order = -1：排在顶层附魔之前：格挡反击加成先乘，暗月有加法项，先后颠倒伤害不同
    @SubscribeEvent(priority = EventPriority.LOW, order = -1)
    public static void onLivingHurt(@NotNull LivingHurtEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        if (!(evt.getSource().getDirectEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity attacker = (LivingEntity) evt.getSource().getDirectEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(attacker, false)) return;

        UUID uuid = attacker.getUUID();

        Integer parryLevel = EnchantmentDataManager.getData(PARRY_LEVEL_KEY, uuid);
        if (parryLevel == null || parryLevel <= 0) {
            return;
        }

        float bonusDamage = evt.getAmount() * parryLevel * (float) BONUS_DAMAGE_PER_LEVEL.get();
        evt.setAmount(evt.getAmount() + bonusDamage);

        EnchantmentDataManager.removeData(PARRY_LEVEL_KEY, uuid);
        EnchantmentDataManager.setCooldown(PARRY_COOLDOWN_KEY, uuid, COOLDOWN_TICKS.getInt());
    }

    private static boolean isAttackFromFront(LivingEntity defender, LivingEntity attacker) {
        double dx = attacker.getX() - defender.getX();
        double dz = attacker.getZ() - defender.getZ();

        float yaw = defender.getYRot();
        double defenderDirX = -Math.sin(Math.toRadians(yaw));
        double defenderDirZ = Math.cos(Math.toRadians(yaw));

        double dot = dx * defenderDirX + dz * defenderDirZ;

        return dot > 0;
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((10 + (enchantmentLevel - 1) * 10) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
