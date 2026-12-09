package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.util.EntityUtil;

import java.util.List;

@AutoRegisterEnchantment(
        id = "vowed_revenge",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND}
)
public class EnchantmentVowedRevenge extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.vowed_revenge.desc，描述里的数是写死的

    private static final String VALUE_ID = "vowed_revenge";

    private static final EnchantmentValues.Handle MAX_SEARCH_RADIUS =
            EnchantmentValues.define(VALUE_ID, "max_search_radius",
                    8, 1, 64);

    private static final EnchantmentValues.Handle DAMAGE_PER_TARGET_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "damage_per_target_per_level",
                    0.025D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle REVENGE_DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "revenge_damage_per_level",
                    0.05D, 0.0D, 2.0D);


    // entities.size() 直接乘进伤害，等级 100、周围 200 个实体时是 501 倍，计数和搜索半径都要封顶
    private static final int MAX_COUNTED_TARGETS = 20;

    public EnchantmentVowedRevenge() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onHurtAsAttacker(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getAttacker();
        LivingEntity victim = ctx.getVictim();

        if (victim == null) {
            return;
        }

        int searchRadius = Math.min(level * 2, MAX_SEARCH_RADIUS.getInt());

        List<LivingEntity> entities = EntityUtil.getNearbyEntities(
                LivingEntity.class,
                attacker,
                searchRadius,
                entityLivingBase -> !entityLivingBase.equals(attacker)
        );

        int countedTargets = Math.min(entities.size(), MAX_COUNTED_TARGETS);

        float damageIncrease = ctx.getDamage() * level * countedTargets * (float) DAMAGE_PER_TARGET_PER_LEVEL.get();
        ctx.addDamage(damageIncrease);

        if (attacker.getLastHurtByMob() != null && attacker.getLastHurtByMob().equals(victim)) {
            float revengeDamage = ctx.getDamage() * level * (float) REVENGE_DAMAGE_PER_LEVEL.get();
            ctx.addDamage(revengeDamage);
        }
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
