package pers.roinflam.carianstyle.enchantment.recollect;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.event.EntityJoinLevelEvent;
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
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.helper.task.SynchronizationTask;
import pers.roinflam.carianstyle.utils.util.EntityLivingUtil;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@AutoRegisterEnchantment(
        id = "living_corpse",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.RECOLLECT,
        rarity = EnchantmentRarity.VERY_RARE,
        type = EnchantType.ARMOR_CHEST,
        slots = {EnchantSlot.CHEST}
)
@EventBusSubscriber
public class EnchantmentLivingCorpse extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.living_corpse.desc，描述里的数是写死的

    private static final String VALUE_ID = "living_corpse";

    private static final EnchantmentValues.Handle LEVEL_CAP =
            EnchantmentValues.define(VALUE_ID, "level_cap",
                    10, 1, 100);

    private static final EnchantmentValues.Handle REVIVE_COOLDOWN =
            EnchantmentValues.define(VALUE_ID, "revive_cooldown",
                    4800, 20, 144000);

    private static final EnchantmentValues.Handle DRAIN_RATIO_PER_SECOND =
            EnchantmentValues.define(VALUE_ID, "drain_ratio_per_second",
                    0.01D, 0.0D, 1.0D);


    private static final String REVIVE_COOLDOWN_KEY = "living_corpse_cooldown";
    private static final String BLEEDING_STATE_KEY = "living_corpse_bleeding";
    private static final int RECOLLECT_ENCHANTABILITY = 35;

    // 玩家切维度实体对象不变，留着原任务；怪物切维度、玩家重新登录是新对象，原任务作废，换新的接上
    private static final Map<UUID, BleedTask> RUNNING_BLEEDS = new ConcurrentHashMap<>();

    public EnchantmentLivingCorpse() {
        super(EnchantmentCategory.ARMOR_CHEST, new EquipmentSlot[]{EquipmentSlot.CHEST});
    }

    private static int getTotalLevel(LivingEntity entity) {
        Enchantment livingCorpse = EnchantmentRegistry.getEnchantmentByClass(EnchantmentLivingCorpse.class);
        if (livingCorpse == null) {
            return 0;
        }

        int totalLevel = 0;
        for (ItemStack armor : entity.getArmorSlots()) {
            if (!armor.isEmpty()) {
                totalLevel += EnchantmentHelper.getItemEnchantmentLevel(livingCorpse, armor);
            }
        }
        totalLevel = applyLevelLimit(livingCorpse, totalLevel, LEVEL_CAP.getInt());
        return totalLevel;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingDeath(@NotNull LivingDeathEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        LivingEntity holder = evt.getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(holder, true)) {
            return;
        }

        UUID uuid = holder.getUUID();

        // 流血期间死亡（耗死或被打死）就是真的死了：清标记，不再复活
        if (Boolean.TRUE.equals(EnchantmentDataManager.getData(BLEEDING_STATE_KEY, uuid))) {
            EnchantmentDataManager.removeData(BLEEDING_STATE_KEY, uuid);
            return;
        }

        int totalLevel = getTotalLevel(holder);
        if (totalLevel <= 0) {
            return;
        }

        if (EnchantmentDataManager.isOnCooldown(REVIVE_COOLDOWN_KEY, uuid)) {
            return;
        }

        evt.setCanceled(true);

        holder.setHealth(holder.getMaxHealth());
        holder.invulnerableTime = 20;

        EnchantmentDataManager.setCooldown(REVIVE_COOLDOWN_KEY, uuid, REVIVE_COOLDOWN.getInt());
        EnchantmentDataManager.setData(BLEEDING_STATE_KEY, uuid, true);

        startBleeding(holder, new BleedTask(holder, evt.getSource(), 5, 75));
    }

    // 没接怪物附魔开关：onLivingDeath 被拦时 BLEEDING_STATE_KEY 设不上，这里对怪物不起作用
    @SubscribeEvent
    public static void onEntityJoinLevel(@NotNull EntityJoinLevelEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        if (!(evt.getEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity holder = (LivingEntity) evt.getEntity();
        UUID uuid = holder.getUUID();

        Boolean bleeding = EnchantmentDataManager.getData(BLEEDING_STATE_KEY, uuid);
        if (bleeding == null || !bleeding) {
            return;
        }

        // 切维度时实体对象没变，原任务接着跑就行，再开一份会双倍扣血
        BleedTask running = RUNNING_BLEEDS.get(uuid);
        if (running != null && running.holder == holder) {
            return;
        }

        startBleeding(holder, new BleedTask(holder, holder.damageSources().fellOutOfWorld(), 6, 30));
    }

    private static void startBleeding(@NotNull LivingEntity holder, @NotNull BleedTask task) {
        BleedTask previous = RUNNING_BLEEDS.put(holder.getUUID(), task);
        if (previous != null) {
            previous.cancel();
        }
        task.start();
    }

    private static final class BleedTask extends SynchronizationTask {
        private final LivingEntity holder;
        private final DamageSource lethalSource;
        private final int baseMultiplier;
        private final int rampDivisor;
        private int tick = 0;

        BleedTask(LivingEntity holder, DamageSource lethalSource, int baseMultiplier, int rampDivisor) {
            super(1, 1);
            this.holder = holder;
            this.lethalSource = lethalSource;
            this.baseMultiplier = baseMultiplier;
            this.rampDivisor = rampDivisor;
        }

        @Override
        public void run() {
            UUID uuid = holder.getUUID();
            if (!holder.isAlive() || !Boolean.TRUE.equals(EnchantmentDataManager.getData(BLEEDING_STATE_KEY, uuid))) {
                finish(uuid);
                return;
            }

            float baseDamage = holder.getMaxHealth() * (float) DRAIN_RATIO_PER_SECOND.get() / 20;
            float damage = baseDamage * baseMultiplier + baseDamage * ++tick / rampDivisor;

            if (holder.getHealth() - damage * 2 > 0) {
                EntityLivingUtil.damageHealthDirectly(holder, damage);
            } else {
                EntityLivingUtil.kill(holder, lethalSource);
                EnchantmentDataManager.removeData(BLEEDING_STATE_KEY, uuid);
                finish(uuid);
            }
        }

        private void finish(UUID uuid) {
            RUNNING_BLEEDS.remove(uuid, this);
            this.cancel();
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
        return ench instanceof EnchantmentFullMoon || ench instanceof EnchantmentTimeReversal;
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
