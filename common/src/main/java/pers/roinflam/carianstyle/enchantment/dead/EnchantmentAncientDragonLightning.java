package pers.roinflam.carianstyle.enchantment.dead;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.level.Level;
import org.apache.commons.lang3.RandomUtils;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.helper.task.SynchronizationTask;
import pers.roinflam.carianstyle.utils.java.random.RandomUtil;
import pers.roinflam.carianstyle.utils.util.EntityUtil;
import pers.roinflam.carianstyle.visual.effect.CarianStyleEffects;

import java.util.ArrayList;
import java.util.List;

// 每个目标一个 SynchronizationTask(40, 5) 长期任务，每次落雷还要给附近玩家发特效包和音效包，目标数必须封顶。
// 要更强的压制感就调单目标落雷上限（level * 15），别放开目标数。
@AutoRegisterEnchantment(
        id = "ancient_dragon_lightning",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.DEAD,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.ARMOR_CHEST,
        slots = {EnchantSlot.CHEST}
)
public class EnchantmentAncientDragonLightning extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.ancient_dragon_lightning.desc，描述里的数是写死的

    private static final String VALUE_ID = "ancient_dragon_lightning";

    private static final EnchantmentValues.Handle MAX_TARGETS =
            EnchantmentValues.define(VALUE_ID, "max_targets",
                    100, 1, 500);

    private static final EnchantmentValues.Handle SEARCH_RADIUS =
            EnchantmentValues.define(VALUE_ID, "search_radius",
                    60, 1, 128);

    private static final EnchantmentValues.Handle SEARCH_HEIGHT =
            EnchantmentValues.define(VALUE_ID, "search_height",
                    15, 1, 128);

    private static final EnchantmentValues.Handle COOLDOWN =
            EnchantmentValues.define(VALUE_ID, "cooldown",
                    1800, 20, 144000);

    private static final EnchantmentValues.Handle DAMAGE_HEALTH_RATIO =
            EnchantmentValues.define(VALUE_ID, "damage_health_ratio",
                    0.05D, 0.0D, 2.0D);

    private static final EnchantmentValues.Handle DAMAGE_MAX_HEALTH_RATIO =
            EnchantmentValues.define(VALUE_ID, "damage_max_health_ratio",
                    0.005D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle KNOCKBACK_STRENGTH =
            EnchantmentValues.define(VALUE_ID, "knockback_strength",
                    0.2D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle MAGNIFICATION_HIGH =
            EnchantmentValues.define(VALUE_ID, "magnification_high",
                    4, 1, 100);

    private static final EnchantmentValues.Handle MAGNIFICATION_MID =
            EnchantmentValues.define(VALUE_ID, "magnification_mid",
                    2, 1, 100);


    public EnchantmentAncientDragonLightning() {
        super(EnchantmentCategory.ARMOR_CHEST, new EquipmentSlot[]{EquipmentSlot.CHEST});
    }

    @Override
    protected void onDeath(@NotNull EnchantmentContext ctx, int level) {
        LivingEntity hurter = ctx.getHolder();

        if (EnchantmentDataManager.isOnCooldown("ancient_dragon_lightning", hurter.getUUID())) {
            return;
        }

        EnchantmentDataManager.setCooldown("ancient_dragon_lightning", hurter.getUUID(), COOLDOWN.getInt());

        List<LivingEntity> nearbyEntities = EntityUtil.getNearbyEntities(
                LivingEntity.class,
                hurter,
                SEARCH_RADIUS.getInt(),
                SEARCH_HEIGHT.getInt(),
                entityLivingBase -> !entityLivingBase.equals(hurter)
        );

        if (nearbyEntities.isEmpty()) {
            return;
        }

        // 要在 randomList 之前截断：分配基数用截断后的数量，不然 level*100 的落雷总量会摊给不存在的目标
        final List<LivingEntity> entities;
        if (nearbyEntities.size() > MAX_TARGETS.getInt()) {
            entities = new ArrayList<>(nearbyEntities.subList(0, MAX_TARGETS.getInt()));
        } else {
            entities = nearbyEntities;
        }

        List<Integer> list = RandomUtil.randomList(level * 100, entities.size());

        for (int i = 0; i < entities.size(); i++) {
            LivingEntity entityLivingBase = entities.get(i);
            int timeLightning = Math.min(list.get(i), level * 15);

            // 分配到 0 次落雷的目标直接跳过，不创建空转任务
            if (timeLightning <= 0) {
                continue;
            }

            new SynchronizationTask(40, 5) {
                private int time = 0;

                @Override
                public void run() {
                    if (++time > timeLightning) {
                        this.cancel();
                        return;
                    }

                    // 先查存活再发包：目标死了或卸载了就不再往空气里劈
                    if (!entityLivingBase.isAlive()) {
                        this.cancel();
                        return;
                    }

                    Level world = entityLivingBase.level();
                    if (world instanceof ServerLevel serverLevel) {
                        // 按实体的视觉节流对这里近乎无效，是故意的：每个目标身上那道雷是打击反馈；雷声按 64 格网格节流。
                        // 客户端会把 4.5 格内的重复落雷合并成一道，高频调用不会叠成一团。
                        CarianStyleEffects.redLightningStrike(serverLevel, entityLivingBase);
                    }

                    entityLivingBase.invulnerableTime = 10;

                    // isThundering() 为 true 时 isRaining() 也是 true，要先判雷暴，累乘的话雷暴成了 8 倍
                    int magnification = 1;
                    if (entityLivingBase.level().isThundering()) {
                        magnification = MAGNIFICATION_HIGH.getInt();
                    } else if (entityLivingBase.level().isRaining()) {
                        magnification = MAGNIFICATION_MID.getInt();
                    }

                    entityLivingBase.hurt(
                            entityLivingBase.damageSources().lightningBolt(),
                            entityLivingBase.getHealth() * (float) DAMAGE_HEALTH_RATIO.get()
                                    + entityLivingBase.getMaxHealth() * (float) DAMAGE_MAX_HEALTH_RATIO.get() * magnification
                    );

                    if (entityLivingBase.onGround()) {
                        double x = RandomUtils.nextBoolean() ?
                                hurter.getX() - entityLivingBase.getX() :
                                entityLivingBase.getX() - hurter.getX();
                        double z = RandomUtils.nextBoolean() ?
                                hurter.getZ() - entityLivingBase.getZ() :
                                entityLivingBase.getZ() - hurter.getZ();
                        entityLivingBase.knockback((float) KNOCKBACK_STRENGTH.get(), x, z);
                    }
                }
            }.start();
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((36 + (enchantmentLevel - 1) * 20) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
