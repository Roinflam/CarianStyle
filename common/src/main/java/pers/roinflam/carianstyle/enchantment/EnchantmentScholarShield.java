package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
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
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.init.CarianStyleEnchantments;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@AutoRegisterEnchantment(
        id = "scholar_shield",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.UNCOMMON,
        customType = "SHIELD",
        slots = {EnchantSlot.MAINHAND, EnchantSlot.OFFHAND}
)
@EventBusSubscriber
public class EnchantmentScholarShield extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.scholar_shield.desc，描述里的数是写死的

    private static final String VALUE_ID = "scholar_shield";

    private static final EnchantmentValues.Handle REFLECT_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "reflect_per_level",
                    0.1D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle REDUCTION_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "reduction_per_level",
                    0.075D, 0.0D, 1.0D);


    // 反伤用 mobAttack 伤害源，会再进 onLivingAttack，两边都举学者盾时会来回反弹。
    // 只拦连锁反伤，onLivingHurt 的举盾减伤照算。
    private static final ThreadLocal<Boolean> PROCESSING_RETALIATION = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public EnchantmentScholarShield() {
        super(CarianStyleEnchantments.getCustomEnchantmentCategory("SHIELD"), new EquipmentSlot[]{
                EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
        });
    }

    // order = 1：排在格挡之后：格挡先开反击窗口，这里反伤的那一下会吃到格挡反击加成，先后颠倒结果不同
    @SubscribeEvent(priority = EventPriority.LOW, order = 1)
    public static void onLivingAttack(@NotNull LivingAttackEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        if (PROCESSING_RETALIATION.get()) {
            return;
        }

        if (!(evt.getSource().getDirectEntity() instanceof LivingEntity attacker)) {
            return;
        }

        LivingEntity victim = evt.getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(victim, false)) return;

        if (!victim.isUsingItem()) {
            return;
        }

        ItemStack activeItem = victim.getUseItem();
        if (activeItem.isEmpty() || !(activeItem.getItem() instanceof ShieldItem)) {
            return;
        }

        Enchantment scholarShield = EnchantmentRegistry.getEnchantmentByClass(EnchantmentScholarShield.class);
        if (scholarShield == null) {
            return;
        }

        int level = EnchantmentHelper.getItemEnchantmentLevel(scholarShield, activeItem);
        level = applyLevelLimit(scholarShield, level, 10);
        if (level <= 0) return;

        PROCESSING_RETALIATION.set(Boolean.TRUE);
        try {
            attacker.hurt(attacker.damageSources().mobAttack(victim), evt.getAmount() * level * (float) REFLECT_PER_LEVEL.get());
        } finally {
            PROCESSING_RETALIATION.set(Boolean.FALSE);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingHurt(@NotNull LivingHurtEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        if (evt.getSource().getDirectEntity() == null) {
            return;
        }

        LivingEntity victim = evt.getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(victim, false)) return;

        if (!victim.isUsingItem()) {
            return;
        }

        ItemStack activeItem = victim.getUseItem();
        if (activeItem.isEmpty() || !(activeItem.getItem() instanceof ShieldItem)) {
            return;
        }

        Enchantment scholarShield = EnchantmentRegistry.getEnchantmentByClass(EnchantmentScholarShield.class);
        if (scholarShield == null) {
            return;
        }

        int level = EnchantmentHelper.getItemEnchantmentLevel(scholarShield, activeItem);
        level = applyLevelLimit(scholarShield, level, 10);
        if (level <= 0) return;

        evt.setAmount(evt.getAmount() - evt.getAmount() * level * (float) REDUCTION_PER_LEVEL.get());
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
