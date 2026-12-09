package pers.roinflam.carianstyle.enchantment;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import pers.roinflam.carianstyle.event.damage.LivingDamageEvent;
import pers.roinflam.carianstyle.event.LivingHealEvent;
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
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.util.DamageSourceUtil;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 每级减伤 12.5%，9 级起系数为负：1.20.1 的 actuallyHurt 判的是 != 0 而不是 > 0，负伤害会一路走到 setHealth，挨打反而回血。
// 治疗削减那侧 4 级就归零，但 heal 里 <= 0 直接 return，不会翻转。
@AutoRegisterEnchantment(
        id = "black_flame_shelter",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.ARMOR_CHEST,
        slots = {EnchantSlot.CHEST},
        conflictsWith = {
                EnchantmentShelterOfFire.class,
                EnchantmentHealingByFire.class
        }
)
@EventBusSubscriber
public class EnchantmentBlackFlameShelter extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.black_flame_shelter.desc，描述里的数是写死的

    private static final String VALUE_ID = "black_flame_shelter";

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);

    // 键名沿用旧的 melee（实际管所有物理伤害），改了老配置就对不上
    private static final EnchantmentValues.Handle MELEE_REDUCTION_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "melee_reduction_per_level",
                    0.125D, 0.0D, 0.5D);

    // 键名沿用旧的 projectile（实际是治疗削减），改了老配置就对不上
    private static final EnchantmentValues.Handle PROJECTILE_REDUCTION_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "projectile_reduction_per_level",
                    0.25D, 0.0D, 0.5D);


    // 卡在 7 级（减伤 87.5%）：8 级就是物理无敌，9 级起伤害变治疗，见类注释。
    // public 是给 CarianStyleConditionDisplay 的 HUD 算减伤百分比用的，那边必须用同一个上限，别复制字面量。
    public static final int MAX_EFFECTIVE_LEVEL = 7;

    public EnchantmentBlackFlameShelter() {
        super(EnchantmentCategory.ARMOR_CHEST, new EquipmentSlot[]{EquipmentSlot.CHEST});
    }

    private static int getTotalLevel(LivingEntity entity) {
        Enchantment blackFlameShelter = EnchantmentRegistry.getEnchantmentByClass(EnchantmentBlackFlameShelter.class);
        if (blackFlameShelter == null) {
            return 0;
        }

        int totalLevel = 0;
        for (ItemStack armor : entity.getArmorSlots()) {
            if (!armor.isEmpty()) {
                totalLevel += EnchantmentHelper.getItemEnchantmentLevel(blackFlameShelter, armor);
            }
        }
        totalLevel = applyLevelLimit(blackFlameShelter, totalLevel, LEVEL_CAP.getInt());
        // 和上面的 levelLimit 是两回事：那个是服主能关的平衡开关，这个是正确性约束，无条件生效。
        // levelLimit 那段现在在这里不起作用，留着是防每级系数调了以后这个上限跟着上移
        totalLevel = Math.min(totalLevel, MAX_EFFECTIVE_LEVEL);
        return totalLevel;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingDamage(@NotNull LivingDamageEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        DamageSource damageSource = evt.getSource();

        if (DamageSourceUtil.isMagicDamage(damageSource) ||
                damageSource.is(DamageTypeTags.BYPASSES_ARMOR)) {
            return;
        }

        LivingEntity holder = evt.getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(holder, false)) return;

        int totalLevel = getTotalLevel(holder);
        if (totalLevel <= 0) {
            return;
        }

        evt.setAmount(evt.getAmount() * (1 - totalLevel * (float) MELEE_REDUCTION_PER_LEVEL.get()));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingHeal(@NotNull LivingHealEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        LivingEntity holder = evt.getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(holder, false)) return;

        int totalLevel = getTotalLevel(holder);
        if (totalLevel <= 0) {
            return;
        }

        evt.setAmount(evt.getAmount() * (1 - totalLevel * (float) PROJECTILE_REDUCTION_PER_LEVEL.get()));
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
        return (int) ((20 + (enchantmentLevel - 1) * 15) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
