package pers.roinflam.carianstyle.enchantment.recollect;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.event.damage.LivingAttackEvent;
import pers.roinflam.carianstyle.event.LivingDeathEvent;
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
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.helper.task.SynchronizationTask;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 持续灼烧、出血、切腹这类直接扣血的不走 onLivingAttack，各处先问 isReversing：逆转期间不扣血、时长照走、不计入储存伤害
// 视觉用状态同步不用定点特效（期间会被击退、会跑位），移除和治疗结算放在同一个任务里，无敌结束时光同帧消失
@AutoRegisterEnchantment(
        id = "time_reversal",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.RECOLLECT,
        rarity = EnchantmentRarity.VERY_RARE,
        type = EnchantType.ARMOR_CHEST,
        slots = {EnchantSlot.CHEST}
)
@EventBusSubscriber
public class EnchantmentTimeReversal extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.time_reversal.desc，描述里的数是写死的

    private static final String VALUE_ID = "time_reversal";

    private static final EnchantmentValues.Handle REVERSAL_COOLDOWN =
            EnchantmentValues.define(VALUE_ID, "reversal_cooldown",
                    6000, 20, 144000);

    private static final EnchantmentValues.Handle ACCUMULATE_WINDOW =
            EnchantmentValues.define(VALUE_ID, "accumulate_window",
                    100, 1, 1200);

    private static final EnchantmentValues.Handle HEAL_RATIO =
            EnchantmentValues.define(VALUE_ID, "heal_ratio",
                    0.25D, 0.0D, 5.0D);


    // 序列号不能和别的同步效果撞：1~3 自定义火焰、4 隐身、5 猩红腐败、6 重力力场、7 冻伤、8 出血、9 切腹、10 睡眠、11 噩兆
    // 放在附魔类不放渲染器：渲染器只在客户端，服务端引用它在混合端会出类加载问题
    public static final int TIME_REVERSAL_SERIAL = 12;

    private static final String REVERSAL_COOLDOWN_KEY = "time_reversal_cooldown";
    private static final String REVERSAL_STATE_KEY = "time_reversal_state";

    // CarianStyleTimeReversalDisplay 复制了一份同样的字符串来读 HUD，改这里要一起改那边，不然 HUD 永远读不到
    private static final String REVERSAL_DAMAGE_KEY = "time_reversal_damage";

    private static final int RECOLLECT_ENCHANTABILITY = 35;

    // 反弹用的是原伤害源，会再进 onLivingAttack，两个都在逆转的实体会来回反弹；
    // 在反弹这一步拦，免疫和累积照常
    private static final ThreadLocal<Boolean> PROCESSING_REFLECT = ThreadLocal.withInitial(() -> Boolean.FALSE);

    // 持续伤害每条每 tick 都要问 isReversing，大多数时候这里是空的，省得每次拼键查数据管理器；是否逆转仍以 REVERSAL_STATE_KEY 为准
    private static final Set<UUID> REVERSING = ConcurrentHashMap.newKeySet();

    public EnchantmentTimeReversal() {
        super(EnchantmentCategory.ARMOR_CHEST, new EquipmentSlot[]{EquipmentSlot.CHEST});
    }

    public static boolean isReversing(@NotNull LivingEntity entity) {
        UUID uuid = entity.getUUID();
        if (!REVERSING.contains(uuid)) {
            return false;
        }
        if (Boolean.TRUE.equals(EnchantmentDataManager.getData(REVERSAL_STATE_KEY, uuid))) {
            return true;
        }
        // 结束任务没跑到（比如中途关服）时状态已过期，顺手清掉
        REVERSING.remove(uuid);
        return false;
    }

    private static int getTotalLevel(LivingEntity entity) {
        Enchantment timeReversal = EnchantmentRegistry.getEnchantmentByClass(EnchantmentTimeReversal.class);
        if (timeReversal == null) {
            return 0;
        }

        int totalLevel = 0;
        for (ItemStack armor : entity.getArmorSlots()) {
            if (!armor.isEmpty()) {
                totalLevel += EnchantmentHelper.getItemEnchantmentLevel(timeReversal, armor);
            }
        }
        return totalLevel;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingDeath(@NotNull LivingDeathEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        LivingEntity holder = evt.getEntity();

        // 这里拦了 REVERSAL_STATE_KEY 就设不上，onLivingAttack 的反弹跟着失效，不用再拦一次
        if (EnchantmentEventHandler.shouldBlockMobTrigger(holder, true)) {
            return;
        }

        UUID uuid = holder.getUUID();

        int totalLevel = getTotalLevel(holder);
        if (totalLevel <= 0) {
            return;
        }

        if (EnchantmentDataManager.isOnCooldown(REVERSAL_COOLDOWN_KEY, uuid)) {
            return;
        }

        evt.setCanceled(true);

        holder.setHealth(1);
        holder.invulnerableTime = 20;

        EnchantmentDataManager.setCooldown(REVERSAL_COOLDOWN_KEY, uuid, REVERSAL_COOLDOWN.getInt());
        EnchantmentDataManager.setData(REVERSAL_STATE_KEY, uuid, true);
        EnchantmentDataManager.setData(REVERSAL_DAMAGE_KEY, uuid, 0f);
        REVERSING.add(uuid);

        // 在这里登记不放进任务：视觉和无敌同帧开始
        ClientSyncEffectManager.addEntity(holder, TIME_REVERSAL_SERIAL);

        new SynchronizationTask(ACCUMULATE_WINDOW.getInt()) {
            @Override
            public void run() {
                if (holder.isAlive()) {
                    Float accumulated = EnchantmentDataManager.getData(REVERSAL_DAMAGE_KEY, uuid);
                    if (accumulated != null) {
                        holder.heal(accumulated * (float) HEAL_RATIO.get());
                    }
                }
                EnchantmentDataManager.removeData(REVERSAL_STATE_KEY, uuid);
                EnchantmentDataManager.removeData(REVERSAL_DAMAGE_KEY, uuid);
                REVERSING.remove(uuid);

                // 不加 isAlive 判断：实体已移除时 removeEntity 是空操作，漏掉这次注销残留条目要等 5 秒后的重同步才清掉
                ClientSyncEffectManager.removeEntity(holder, TIME_REVERSAL_SERIAL);
            }
        }.start();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingAttack(@NotNull LivingAttackEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        LivingEntity holder = evt.getEntity();
        UUID uuid = holder.getUUID();

        int totalLevel = getTotalLevel(holder);
        if (totalLevel <= 0) {
            return;
        }

        Boolean inReversal = EnchantmentDataManager.getData(REVERSAL_STATE_KEY, uuid);
        if (inReversal == null || !inReversal) {
            return;
        }

        if (evt.getEntity().equals(evt.getSource().getEntity())) {
            return;
        }

        evt.setCanceled(true);

        Float accumulated = EnchantmentDataManager.getData(REVERSAL_DAMAGE_KEY, uuid);
        if (accumulated == null) {
            accumulated = 0f;
        }
        EnchantmentDataManager.setData(REVERSAL_DAMAGE_KEY, uuid, accumulated + evt.getAmount());

        if (evt.getSource().getEntity() instanceof LivingEntity) {
            // 另一个逆转实体反弹过来的这一下不再反弹；免疫和累积上面已经做了
            if (PROCESSING_REFLECT.get()) {
                return;
            }

            LivingEntity attacker = (LivingEntity) evt.getSource().getEntity();

            PROCESSING_REFLECT.set(Boolean.TRUE);
            try {
                attacker.hurt(evt.getSource(), evt.getAmount());
            } finally {
                PROCESSING_REFLECT.set(Boolean.FALSE);
            }
        }
    }

    @Override
    protected boolean checkCompatibility(Enchantment ench) {
        if (isDeadEnchantment(ench)) {
            return false;
        }
        return super.checkCompatibility(ench);
    }

    private boolean isDeadEnchantment(Enchantment ench) {
        return ench instanceof EnchantmentFullMoon || ench instanceof EnchantmentLivingCorpse;
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) (RECOLLECT_ENCHANTABILITY * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}
