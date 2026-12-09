package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.Enchantments;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeManager;
import pers.roinflam.carianstyle.dynamicattr.dynamiceffect.DynamicAttributes;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

@AutoRegisterEnchantment(
        id = "concealing_veil",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.VERY_RARE,
        type = EnchantType.ARMOR,
        slots = {EnchantSlot.HEAD, EnchantSlot.CHEST, EnchantSlot.LEGS, EnchantSlot.FEET}
)
public class EnchantmentConcealingVeil extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.concealing_veil.desc，描述里的数是写死的

    private static final String VALUE_ID = "concealing_veil";


    // 公开给 CarianStyleConditionDisplay 的 HUD 读冷却用：冷却按字符串键存，HUD 那边复制字面量的话，
    // 这里改了键名那边不会跟着改，HUD 会一直显示无冷却
    public static final String BATTLE_COOLDOWN_KEY = "concealing_veil_battle";

    // 用 defineShared：客户端的 CarianStyleConditionDisplay 拿它画倒计时，配置各端一份，
    // 不下发的话服主改了时长，进度条就和实际状态对不上
    public static final EnchantmentValues.Handle BATTLE_DURATION =
            EnchantmentValues.defineShared(VALUE_ID, "battle_duration", 60, 1, 12000);

    // 靠每 tick 续期维持，调大只会让条件没了以后隐身多拖几 tick
    private static final EnchantmentValues.Handle STEALTH_REFRESH_TICKS =
            EnchantmentValues.define(VALUE_ID, "stealth_refresh_ticks", 2, 1, 100);

    public EnchantmentConcealingVeil() {
        super(EnchantmentCategory.ARMOR, new EquipmentSlot[]{
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET
        });
    }

    @Override
    protected void onAttackLowest(@NotNull EnchantmentContext ctx, int level) {
        if (ctx.isHolderPlayer()) {
            EnchantmentDataManager.setCooldown(
                    BATTLE_COOLDOWN_KEY,
                    ctx.getHolder().getUUID(),
                    BATTLE_DURATION.getInt()
            );
        }
    }

    @Override
    protected void onHurtAsVictimLowest(@NotNull EnchantmentContext ctx, int level) {
        if (ctx.isHolderPlayer()) {
            EnchantmentDataManager.setCooldown(
                    BATTLE_COOLDOWN_KEY,
                    ctx.getHolder().getUUID(),
                    BATTLE_DURATION.getInt()
            );
        }
    }

    @Override
    protected void onPlayerTick(@NotNull EnchantmentContext ctx, int level) {
        if (!ctx.getHolderAsPlayer().isShiftKeyDown()) {
            return;
        }

        if (EnchantmentDataManager.isOnCooldown(BATTLE_COOLDOWN_KEY, ctx.getHolder().getUUID())) {
            return;
        }

        DynamicAttributeManager.apply(ctx.getHolder(),
                DynamicAttributes.STEALTH.createInstance(STEALTH_REFRESH_TICKS.getInt(), 0));
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) (30 * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }

    @Override
    protected boolean checkCompatibility(@NotNull Enchantment ench) {
        return super.checkCompatibility(ench) && !ench.equals(Enchantments.ALL_DAMAGE_PROTECTION);
    }
}
