package pers.roinflam.carianstyle.enchantment;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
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
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.helper.AttackCooldownHelper;
import pers.roinflam.carianstyle.utils.helper.task.SynchronizationTask;
import pers.roinflam.carianstyle.visual.effect.CarianStyleCombatArtEffects;

@AutoRegisterEnchantment(
        id = "waterfowl_flurry",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.WEAPON,
        slots = {EnchantSlot.MAINHAND},
        forceTreasure = true
)
public class EnchantmentWaterfowlFlurry extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.waterfowl_flurry.desc，描述里的数是写死的

    private static final String VALUE_ID = "waterfowl_flurry";

    private static final EnchantmentValues.Handle MARKER_DURATION =
            EnchantmentValues.define(VALUE_ID, "marker_duration",
                    100, 20, 1200);

    private static final EnchantmentValues.Handle HIT_INTERVAL =
            EnchantmentValues.define(VALUE_ID, "hit_interval",
                    2, 1, 40);

    private static final EnchantmentValues.Handle HIT_INVULNERABLE_TIME =
            EnchantmentValues.define(VALUE_ID, "hit_invulnerable_time",
                    10, 0, 40);


    private static final String DAMAGE_TYPE_MARKER = "waterfowl_dance_marker";

    public EnchantmentWaterfowlFlurry() {
        super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @Override
    protected void onHurtAsAttackerHighest(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity attacker = ctx.getHolder();
        LivingEntity victim = ctx.getVictim();
        DamageSource damageSource = ctx.getDamageSource();

        if (victim == null || damageSource == null) {
            return;
        }

        if (attacker instanceof Player) {
            if (!isJustSwung((Player) attacker)) {
                return;
            }
            // 不能当场清零：同一下挥击里排在后面的蓄力判断（命定之死在 LOWEST）会读到 0，全部失效。
            // 下一 tick 开头清零，补刀段读到的是清零后的蓄力，满蓄力附魔不会每段都再触发一遍。
            AttackCooldownHelper.resetNextTick((Player) attacker);
        }

        // 后面几段的伤害也会进这里，带标记的不再拆段
        if (EnchantmentDataManager.getData(DAMAGE_TYPE_MARKER, attacker.getUUID()) != null) {
            return;
        }

        // 防止与死亡之刃冲突
        if ("deathBlade".equals(damageSource.getMsgId()) || "noDeathBlade".equals(damageSource.getMsgId())) {
            return;
        }

        float damagePerHit = ctx.getDamage() / (level + 1);
        ctx.setDamage(damagePerHit);

        EnchantmentDataManager.setData(DAMAGE_TYPE_MARKER, attacker.getUUID(), true, MARKER_DURATION.getInt());

        // 首段刀光放这里不放任务里：这一下的伤害正在结算，晚一帧出就和打击感对不上
        spawnSlash(attacker, 0);

        new SynchronizationTask(1, HIT_INTERVAL.getInt()) {
            private int time = 0;

            @Override
            public void run() {
                if (++time > level || !victim.isAlive()) {
                    EnchantmentDataManager.removeData(DAMAGE_TYPE_MARKER, attacker.getUUID());
                    this.cancel();
                    return;
                }

                // 放在存活判断之后：目标死了就不再补刀光
                spawnSlash(attacker, time);

                victim.invulnerableTime = HIT_INVULNERABLE_TIME.getInt();
                victim.hurt(damageSource, damagePerHit);
            }
        }.start();
    }

    // 取攻击者当前的位置和朝向，不用首段的快照：乱舞要持续好几 tick，人会走动、转身
    private static void spawnSlash(@NotNull LivingEntity attacker, int segmentIndex) {
        if (attacker.level() instanceof ServerLevel serverLevel) {
            CarianStyleCombatArtEffects.waterfowlFlurry(serverLevel, attacker, segmentIndex);
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((30 + (enchantmentLevel - 1) * 30) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
