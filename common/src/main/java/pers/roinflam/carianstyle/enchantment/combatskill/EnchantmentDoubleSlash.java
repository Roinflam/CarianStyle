package pers.roinflam.carianstyle.enchantment.combatskill;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.utils.helper.AttackCooldownHelper;
import pers.roinflam.carianstyle.utils.java.random.RandomUtil;
import pers.roinflam.carianstyle.utils.util.EntityLivingUtil;
import pers.roinflam.carianstyle.visual.effect.CarianStyleCombatArtEffects;

@AutoRegisterEnchantment(
        id = "double_slash",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.COMBAT_SKILL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND}
)
public class EnchantmentDoubleSlash extends EnchantmentBase {

    public EnchantmentDoubleSlash() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onHurtAsAttacker(@NotNull EnchantmentContext ctx, int level) {
        // 排除水鸟乱舞伤害（防止递归）
        if (ctx.getDamageSource() != null && "waterfowlDance".equals(ctx.getDamageSource().getMsgId())) {
            return;
        }

        if (!ctx.isHolderPlayer()) {
            return;
        }

        Player player = ctx.getHolderAsPlayer();
        LivingEntity victim = ctx.getVictim();

        if (victim == null) {
            return;
        }

        if (!isJustSwung(player)) {
            return;
        }

        // 冷却延后到下一 tick 开头清零：直接清零会让同一下挥击里后面的蓄力判断（如命定之死）全部失效。
        // 同一 tick 只结算一次，横扫副目标、范围伤害的其它目标、主副手都带本附魔时不再各结算一遍。
        if (!AttackCooldownHelper.spendSwing(player)) {
            return;
        }

        if (!RandomUtil.percentageChance(level * 5 + 20)) {
            return;
        }

        victim.invulnerableTime = 10;

        float extraDamage = ctx.getDamage() * level * 0.2f;
        EntityLivingUtil.creditKill(victim, player);
        victim.hurt(victim.damageSources().magic(), extraDamage);

        if (player.level() instanceof ServerLevel serverLevel) {
            CarianStyleCombatArtEffects.doubleSlash(serverLevel, player, victim);
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((20 + (enchantmentLevel - 1) * 8) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
