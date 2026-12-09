package pers.roinflam.carianstyle.base.enchantment;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.event.LivingDeathEvent;
import pers.roinflam.carianstyle.event.LivingHealEvent;
import pers.roinflam.carianstyle.event.damage.LivingAttackEvent;
import pers.roinflam.carianstyle.event.damage.LivingDamageEvent;
import pers.roinflam.carianstyle.event.damage.LivingHurtEvent;
import pers.roinflam.carianstyle.event.CriticalHitEvent;
import pers.roinflam.carianstyle.event.PlayerEvent;
import pers.roinflam.carianstyle.event.ServerStoppedEvent;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.config.ConfigLoader;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.PlayerTickEvent;
import pers.roinflam.carianstyle.event.ServerTickEvent;

// 伤害事件在 HIGHEST 扫一次缓存，后面几个优先级复用；LOWEST 带 receiveCanceled，事件被取消了也要清缓存。
// 玩家装备按槽位记物品对象和附魔列表（EquipmentStamp），不看整个 tag：科技模组物品的能量 NBT 每 tick 都在变。
// 每 20 刻强制重扫一次，兜住原地改附魔等级这类看不出来的情况。
// 怪物死亡类开关拦三处：scanEntity 按 DEAD 分类、handleLivingDeath 入口、独立监听死亡的附魔自己调 shouldBlockMobTrigger。
@EventBusSubscriber
public class EnchantmentEventHandler {

    private static final Map<Integer, List<CachedEnchantmentEntry>> EVENT_CACHE = new ConcurrentHashMap<>();

    private static class CachedEnchantmentEntry {
        final EnchantmentBase enchantment;
        final int level;
        final ItemStack stack;
        final LivingEntity holder;
        final boolean isAttacker;

        CachedEnchantmentEntry(EnchantmentBase enchantment, int level, ItemStack stack,
                               LivingEntity holder, boolean isAttacker) {
            this.enchantment = enchantment;
            this.level = level;
            this.stack = stack;
            this.holder = holder;
            this.isAttacker = isAttacker;
        }
    }

    private static final int FORCE_RESCAN_INTERVAL = 20;

    private static final Map<UUID, PlayerEquipmentCache> PLAYER_TICK_CACHE = new ConcurrentHashMap<>();

    private static class PlayerEquipmentCache {
        private final EquipmentStamp[] stamps = newStamps();
        /** 每个槽位自己的条目；只重扫变了的槽位，合起来的顺序和整扫一遍完全一样 */
        @SuppressWarnings("unchecked")
        private final List<TickEnchantmentEntry>[] slotEntries = new List[ALL_SLOTS.length];
        private List<TickEnchantmentEntry> tickEntries = Collections.emptyList();
        private int ticksSinceForceRescan = 0;
        private int configGeneration = Integer.MIN_VALUE;

        private int lastTickStamp = -1;

        // 同一 tick 只在第一次调用时判变、推进强制重扫的计数：独立监听器也来取快照，一 tick 会调好几次，
        // 不这样的话「20 刻一次」的强制重扫会成倍加快。装备一个 tick 内不变，谁先调都一样。
        List<TickEnchantmentEntry> getOrRescan(Player player) {
            int now = player.tickCount;
            if (now == lastTickStamp) {
                return tickEntries;
            }
            lastTickStamp = now;

            ticksSinceForceRescan++;
            boolean forceRescan = ticksSinceForceRescan >= FORCE_RESCAN_INTERVAL;
            if (forceRescan) {
                ticksSinceForceRescan = 0;
            }
            // 条目还取决于配置（禁用名单、levelLimit、等级衰减），配置重载过就整扫一遍；不动强制重扫的计数
            int generation = ConfigLoader.bakeGeneration();
            if (generation != configGeneration) {
                configGeneration = generation;
                forceRescan = true;
            }

            boolean anyChanged = false;
            for (int i = 0; i < ALL_SLOTS.length; i++) {
                ItemStack stack = player.getItemBySlot(ALL_SLOTS[i]);
                // 判变每个槽位都要做（顺带把新对象记下）；强制重扫时不管变没变都重扫
                boolean changed = stamps[i].update(stack);
                if (changed || forceRescan || slotEntries[i] == null) {
                    slotEntries[i] = scanSlot(ALL_SLOTS[i], stack);
                    anyChanged = true;
                }
            }

            if (anyChanged) {
                List<TickEnchantmentEntry> merged = new ArrayList<>();
                for (List<TickEnchantmentEntry> part : slotEntries) {
                    merged.addAll(part);
                }
                tickEntries = merged.isEmpty() ? Collections.emptyList() : merged;
            }

            return tickEntries;
        }

        private static List<TickEnchantmentEntry> scanSlot(EquipmentSlot slot, ItemStack stack) {
            if (stack.isEmpty()) return Collections.emptyList();
            List<TickEnchantmentEntry> entries = null;
            Map<Enchantment, Integer> enchantments = ownEnchantments(stack);
            for (Map.Entry<Enchantment, Integer> entry : enchantments.entrySet()) {
                if (!(entry.getKey() instanceof EnchantmentBase base)) continue;
                if (base.isDisabled()) continue;
                if (!base.worksIn(slot)) continue;
                int level = base.applyLevelLimit(entry.getValue());
                if (level <= 0) continue;
                if (entries == null) entries = new ArrayList<>(2);
                entries.add(new TickEnchantmentEntry(base, level, stack, slot));
            }
            return entries == null ? Collections.emptyList() : entries;
        }
    }

    private static final EquipmentSlot[] ALL_SLOTS = EquipmentSlot.values();

    private static EquipmentStamp[] newStamps() {
        EquipmentStamp[] stamps = new EquipmentStamp[ALL_SLOTS.length];
        for (int i = 0; i < stamps.length; i++) {
            stamps[i] = new EquipmentStamp();
        }
        return stamps;
    }

    private static class TickEnchantmentEntry {
        final EnchantmentBase enchantment;
        final int level;
        final ItemStack stack;
        final EquipmentSlot slot;

        TickEnchantmentEntry(EnchantmentBase enchantment, int level, ItemStack stack,
                             EquipmentSlot slot) {
            this.enchantment = enchantment;
            this.level = level;
            this.stack = stack;
            this.slot = slot;
        }
    }

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    // 给挂了自己 @SubscribeEvent 的附魔用：同一 tick 不管多少监听器来问，装备只扫一遍。
    // 和直接调 EnchantmentHelper 不同，会跳过被禁用的附魔、套用等级上限。非玩家直接查：怪物没有清理时机，不给它们建缓存。
    public static int levelIn(@Nonnull LivingEntity holder, @Nonnull Enchantment enchantment,
                              @Nonnull EquipmentSlot slot) {
        if (!(holder instanceof Player player)) {
            if (enchantment instanceof EnchantmentBase base && !base.worksIn(slot)) {
                return 0;
            }
            return EnchantmentHelper.getItemEnchantmentLevel(enchantment, holder.getItemBySlot(slot));
        }
        for (TickEnchantmentEntry entry : snapshotOf(player)) {
            if (entry.slot == slot && entry.enchantment == enchantment) {
                return entry.level;
            }
        }
        return 0;
    }

    public static int levelInHand(@Nonnull LivingEntity holder, @Nonnull Enchantment enchantment,
                                  @Nonnull InteractionHand hand) {
        return levelIn(holder, enchantment,
                hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
    }

    public static int mainHand(@Nonnull LivingEntity holder, @Nonnull Enchantment enchantment) {
        return levelIn(holder, enchantment, EquipmentSlot.MAINHAND);
    }

    public static int totalIn(@Nonnull LivingEntity holder, @Nonnull Enchantment enchantment,
                              @Nonnull EquipmentSlot... slots) {
        if (!(holder instanceof Player player)) {
            int sum = 0;
            for (EquipmentSlot slot : slots) {
                if (enchantment instanceof EnchantmentBase base && !base.worksIn(slot)) {
                    continue;
                }
                sum += EnchantmentHelper.getItemEnchantmentLevel(enchantment, holder.getItemBySlot(slot));
            }
            return sum;
        }
        int sum = 0;
        for (TickEnchantmentEntry entry : snapshotOf(player)) {
            if (entry.enchantment != enchantment) {
                continue;
            }
            for (EquipmentSlot slot : slots) {
                if (entry.slot == slot) {
                    sum += entry.level;
                    break;
                }
            }
        }
        return sum;
    }

    public static int armorTotal(@Nonnull LivingEntity holder, @Nonnull Enchantment enchantment) {
        return totalIn(holder, enchantment, ARMOR_SLOTS);
    }

    public static boolean hasTickEnchantments(@Nonnull Player player) {
        return !snapshotOf(player).isEmpty();
    }

    // 返回的快照是共用的，调用方不能改
    @Nonnull
    private static List<TickEnchantmentEntry> snapshotOf(@Nonnull Player player) {
        return PLAYER_TICK_CACHE
                .computeIfAbsent(player.getUUID(), uuid -> new PlayerEquipmentCache())
                .getOrRescan(player);
    }

    // 给独立监听 LivingDeathEvent 的濒死类附魔（满月、死诞者、时间逆转）用，它们不经过 scanEntity
    public static boolean shouldBlockMobTrigger(@Nonnull LivingEntity holder, boolean isDeathTrigger) {
        if (holder instanceof Player) {
            return false;
        }

        if (!ConfigLoader.allowMobTriggerEnchantments) {
            return true;
        }

        if (isDeathTrigger && !ConfigLoader.allowMobTriggerDeathEnchantments) {
            return true;
        }

        return false;
    }

    // 附魔书是铁砧上转移附魔的材料，不是装备：原版 getEnchantments 会读书里存的，拿本暗月附魔书就有夜视。
    // 只读物品自身的，和 getItemEnchantmentLevel 口径一致。
    @Nonnull
    public static Map<Enchantment, Integer> ownEnchantments(@Nonnull ItemStack stack) {
        return EnchantmentHelper.deserializeEnchantments(stack.getEnchantmentTags());
    }

    // 两手都有同一个附魔时只认等级高的，一样高认主手；副手单独拿照旧生效。
    // 只在结算效果时用，等级查询（mainHand 等）按槽位照实返回。
    private static boolean shadowedByOtherHand(@Nonnull LivingEntity holder, @Nonnull EnchantmentBase base,
                                               @Nonnull EquipmentSlot slot, int level) {
        if (slot != EquipmentSlot.MAINHAND && slot != EquipmentSlot.OFFHAND) {
            return false;
        }
        boolean mainHand = slot == EquipmentSlot.MAINHAND;
        ItemStack other = holder.getItemBySlot(mainHand ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND);
        if (other.isEmpty()) {
            return false;
        }
        int otherLevel = base.applyLevelLimit(EnchantmentHelper.getItemEnchantmentLevel(base, other));
        return mainHand ? otherLevel > level : otherLevel >= level;
    }

    private static boolean isDeadCategoryEnchantment(@Nonnull EnchantmentBase enchantment) {
        AutoRegisterEnchantment ann = enchantment.getClass().getAnnotation(AutoRegisterEnchantment.class);
        if (ann == null) {
            return false;
        }
        return ann.category() == pers.roinflam.carianstyle.annotation.EnchantmentCategory.DEAD;
    }

    private static void scanEntity(@Nonnull List<CachedEnchantmentEntry> entries,
                                   @Nonnull LivingEntity holder,
                                   boolean isAttacker) {

        boolean holderIsPlayer = holder instanceof Player;
        if (!holderIsPlayer && !ConfigLoader.allowMobTriggerEnchantments) {
            return;
        }

        for (ScannedEnchantment found : scanEquipment(holder)) {
            entries.add(new CachedEnchantmentEntry(found.enchantment, found.level, found.stack, holder, isAttacker));
        }
    }

    private static final class ScannedEnchantment {
        final EnchantmentBase enchantment;
        final int level;
        final ItemStack stack;

        ScannedEnchantment(EnchantmentBase enchantment, int level, ItemStack stack) {
            this.enchantment = enchantment;
            this.level = level;
            this.stack = stack;
        }
    }

    private static final class DamageScan {
        final net.minecraft.world.level.Level level;
        final long gameTime;
        final int configGeneration;
        final EquipmentStamp[] stamps;
        final List<ScannedEnchantment> found;

        DamageScan(net.minecraft.world.level.Level level, long gameTime, int configGeneration,
                   EquipmentStamp[] stamps, List<ScannedEnchantment> found) {
            this.level = level;
            this.gameTime = gameTime;
            this.configGeneration = configGeneration;
            this.stamps = stamps;
            this.found = found;
        }

        boolean stillValid(LivingEntity holder, net.minecraft.world.level.Level now, long time, int generation) {
            if (level != now || gameTime != time || configGeneration != generation) {
                return false;
            }
            for (int i = 0; i < ALL_SLOTS.length; i++) {
                if (!stamps[i].matches(holder.getItemBySlot(ALL_SLOTS[i]))) {
                    return false;
                }
            }
            return true;
        }
    }

    // 攻击、受伤、扣血三段的 HIGHEST 各建一次缓存，一个实体同一 tick 挨好几下时，每次都要重新解析双方装备的附魔 NBT。
    // 同一 tick 装备没换（EquipmentStamp 判）就复用；中途换了、换维度、配置重载了照旧重扫。
    private static final Map<LivingEntity, DamageScan> DAMAGE_SCAN = new IdentityHashMap<>();

    @SubscribeEvent
    public static void clearDamageScanEachTick(@Nonnull ServerTickEvent.Pre event) {
        synchronized (DAMAGE_SCAN) {
            if (!DAMAGE_SCAN.isEmpty()) {
                DAMAGE_SCAN.clear();
            }
        }
    }

    /**
     * 关服时整表清空（玩家装备缓存一并清）：表里的实体连着所在世界，单人存档退回主菜单后不会再有服务端 tick 来清，
     * 不清的话旧世界一直放不掉。不能改成 tick 末尾清，玩家攻击包在两个 tick 之间处理，要靠开头那次。
     */
    @SubscribeEvent
    public static void clearDamageScanOnStop(@Nonnull ServerStoppedEvent event) {
        synchronized (DAMAGE_SCAN) {
            DAMAGE_SCAN.clear();
        }
        PLAYER_TICK_CACHE.clear();
    }

    @Nonnull
    private static List<ScannedEnchantment> scanEquipment(@Nonnull LivingEntity holder) {
        net.minecraft.world.level.Level level = holder.level();
        long time = level.getGameTime();
        int generation = ConfigLoader.bakeGeneration();
        DamageScan cached;
        synchronized (DAMAGE_SCAN) {
            cached = DAMAGE_SCAN.get(holder);
        }
        if (cached != null && cached.stillValid(holder, level, time, generation)) {
            return cached.found;
        }
        EquipmentStamp[] stamps = newStamps();
        for (int i = 0; i < ALL_SLOTS.length; i++) {
            stamps[i].update(holder.getItemBySlot(ALL_SLOTS[i]));
        }
        List<ScannedEnchantment> found = scanEquipmentNow(holder);
        synchronized (DAMAGE_SCAN) {
            DAMAGE_SCAN.put(holder, new DamageScan(level, time, generation, stamps, found));
        }
        return found;
    }

    @Nonnull
    private static List<ScannedEnchantment> scanEquipmentNow(@Nonnull LivingEntity holder) {
        boolean holderIsPlayer = holder instanceof Player;
        boolean filterDeathEnchantmentsInLoop = !holderIsPlayer
                && !ConfigLoader.allowMobTriggerDeathEnchantments;

        List<ScannedEnchantment> found = null;
        for (EquipmentSlot slot : ALL_SLOTS) {
            ItemStack stack = holder.getItemBySlot(slot);
            if (stack.isEmpty()) continue;

            Map<Enchantment, Integer> enchantments = ownEnchantments(stack);
            for (Map.Entry<Enchantment, Integer> entry : enchantments.entrySet()) {
                if (!(entry.getKey() instanceof EnchantmentBase base)) continue;

                if (base.isDisabled()) continue;
                if (!base.worksIn(slot)) continue;

                // DEAD 分类里有走 onDamageAsVictimLowest 的（EnchantmentEpilepsySpread），扫描时就要滤掉
                if (filterDeathEnchantmentsInLoop && isDeadCategoryEnchantment(base)) {
                    continue;
                }

                int level = base.applyLevelLimit(entry.getValue());
                if (level <= 0) continue;
                if (shadowedByOtherHand(holder, base, slot, level)) continue;
                if (found == null) found = new ArrayList<>(4);
                found.add(new ScannedEnchantment(base, level, stack));
            }
        }
        return found == null ? Collections.emptyList() : found;
    }

    private static List<CachedEnchantmentEntry> buildDamageEventCache(
            @Nonnull LivingEntity victim,
            @Nullable LivingEntity attacker) {
        List<CachedEnchantmentEntry> entries = new ArrayList<>();

        if (attacker != null) {
            scanEntity(entries, attacker, true);
        }

        scanEntity(entries, victim, false);

        return entries;
    }

    private static void dispatchFromCache(int cacheKey, @Nonnull Object event,
                                          @Nonnull EventPriority priority,
                                          @Nullable net.minecraft.world.damagesource.DamageSource source,
                                          @Nullable LivingEntity victim) {
        List<CachedEnchantmentEntry> entries = EVENT_CACHE.get(cacheKey);
        if (entries == null) return;

        for (CachedEnchantmentEntry entry : entries) {
            LivingEntity ctxAttacker = entry.isAttacker ? entry.holder :
                    (source != null && source.getEntity() instanceof LivingEntity le ? le : null);

            EnchantmentContext ctx = new EnchantmentContext(
                    event, entry.holder, entry.stack, entry.level,
                    ctxAttacker, victim, source
            );

            if (event instanceof LivingAttackEvent) {
                EnchantmentBase.dispatchLivingAttackEvent(entry.enchantment, ctx, entry.level, priority, entry.isAttacker);
            } else if (event instanceof LivingHurtEvent) {
                EnchantmentBase.dispatchLivingHurtEvent(entry.enchantment, ctx, entry.level, priority, entry.isAttacker);
            } else if (event instanceof LivingDamageEvent) {
                EnchantmentBase.dispatchLivingDamageEvent(entry.enchantment, ctx, entry.level, priority, entry.isAttacker);
            }
        }
    }

    @Nullable
    private static LivingEntity getAttacker(@Nonnull net.minecraft.world.damagesource.DamageSource source) {
        if (source.getDirectEntity() instanceof LivingEntity le) return le;
        if (source.getEntity() instanceof LivingEntity le) return le;
        return null;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void handleLivingAttackHighest(@Nonnull LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide) return;
        int key = System.identityHashCode(event);
        LivingEntity victim = event.getEntity();
        LivingEntity attacker = getAttacker(event.getSource());
        EVENT_CACHE.put(key, buildDamageEventCache(victim, attacker));
        dispatchFromCache(key, event, EventPriority.HIGHEST, event.getSource(), victim);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void handleLivingAttackHigh(@Nonnull LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide) return;
        dispatchFromCache(System.identityHashCode(event), event, EventPriority.HIGH, event.getSource(), event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void handleLivingAttackNormal(@Nonnull LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide) return;
        dispatchFromCache(System.identityHashCode(event), event, EventPriority.NORMAL, event.getSource(), event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void handleLivingAttackLow(@Nonnull LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide) return;
        dispatchFromCache(System.identityHashCode(event), event, EventPriority.LOW, event.getSource(), event.getEntity());
    }

    // order = -1：本档有钉到前面的监听，中央分发仍要排在本档最前
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true, order = -1)
    public static void handleLivingAttackLowest(@Nonnull LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide) return;
        int key = System.identityHashCode(event);
        if (!event.isCanceled()) {
            dispatchFromCache(key, event, EventPriority.LOWEST, event.getSource(), event.getEntity());
        }
        EVENT_CACHE.remove(key);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void handleLivingHurtHighest(@Nonnull LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) return;
        int key = System.identityHashCode(event);
        LivingEntity victim = event.getEntity();
        LivingEntity attacker = getAttacker(event.getSource());
        EVENT_CACHE.put(key, buildDamageEventCache(victim, attacker));
        dispatchFromCache(key, event, EventPriority.HIGHEST, event.getSource(), victim);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void handleLivingHurtHigh(@Nonnull LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) return;
        dispatchFromCache(System.identityHashCode(event), event, EventPriority.HIGH, event.getSource(), event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void handleLivingHurtNormal(@Nonnull LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) return;
        dispatchFromCache(System.identityHashCode(event), event, EventPriority.NORMAL, event.getSource(), event.getEntity());
    }

    // order = -1：本档有钉到前面的监听，中央分发仍要排在本档最前
    @SubscribeEvent(priority = EventPriority.LOW, order = -1)
    public static void handleLivingHurtLow(@Nonnull LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) return;
        dispatchFromCache(System.identityHashCode(event), event, EventPriority.LOW, event.getSource(), event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void handleLivingHurtLowest(@Nonnull LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) return;
        int key = System.identityHashCode(event);
        if (!event.isCanceled()) {
            dispatchFromCache(key, event, EventPriority.LOWEST, event.getSource(), event.getEntity());
        }
        EVENT_CACHE.remove(key);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void handleLivingDamageHighest(@Nonnull LivingDamageEvent event) {
        if (event.getEntity().level().isClientSide) return;
        int key = System.identityHashCode(event);
        LivingEntity victim = event.getEntity();
        LivingEntity attacker = getAttacker(event.getSource());
        EVENT_CACHE.put(key, buildDamageEventCache(victim, attacker));
        dispatchFromCache(key, event, EventPriority.HIGHEST, event.getSource(), victim);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void handleLivingDamageHigh(@Nonnull LivingDamageEvent event) {
        if (event.getEntity().level().isClientSide) return;
        dispatchFromCache(System.identityHashCode(event), event, EventPriority.HIGH, event.getSource(), event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void handleLivingDamageNormal(@Nonnull LivingDamageEvent event) {
        if (event.getEntity().level().isClientSide) return;
        dispatchFromCache(System.identityHashCode(event), event, EventPriority.NORMAL, event.getSource(), event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void handleLivingDamageLow(@Nonnull LivingDamageEvent event) {
        if (event.getEntity().level().isClientSide) return;
        dispatchFromCache(System.identityHashCode(event), event, EventPriority.LOW, event.getSource(), event.getEntity());
    }

    // order = -1：本档有钉到前面的监听，中央分发仍要排在本档最前
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true, order = -1)
    public static void handleLivingDamageLowest(@Nonnull LivingDamageEvent event) {
        if (event.getEntity().level().isClientSide) return;
        int key = System.identityHashCode(event);
        if (!event.isCanceled()) {
            dispatchFromCache(key, event, EventPriority.LOWEST, event.getSource(), event.getEntity());
        }
        EVENT_CACHE.remove(key);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void handleLivingDeath(@Nonnull LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide) return;
        LivingEntity victim = event.getEntity();

        if (shouldBlockMobTrigger(victim, true)) {
            return;
        }

        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = victim.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            for (Map.Entry<Enchantment, Integer> entry : ownEnchantments(stack).entrySet()) {
                if (!(entry.getKey() instanceof EnchantmentBase base)) continue;
                if (base.isDisabled()) continue;
                if (!base.worksIn(slot)) continue;
                int level = base.applyLevelLimit(entry.getValue());
                if (level > 0 && !shadowedByOtherHand(victim, base, slot, level)) {
                    EnchantmentContext ctx = new EnchantmentContext(event, victim, stack, level, null, victim, event.getSource());
                    base.onDeath(ctx, level);
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void handleLivingHeal(@Nonnull LivingHealEvent event) {
        if (event.getEntity().level().isClientSide) return;
        LivingEntity healer = event.getEntity();

        if (shouldBlockMobTrigger(healer, false)) {
            return;
        }

        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = healer.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            for (Map.Entry<Enchantment, Integer> entry : ownEnchantments(stack).entrySet()) {
                if (!(entry.getKey() instanceof EnchantmentBase base)) continue;
                if (base.isDisabled()) continue;
                if (!base.worksIn(slot)) continue;
                int level = base.applyLevelLimit(entry.getValue());
                if (level > 0 && !shadowedByOtherHand(healer, base, slot, level)) {
                    EnchantmentContext ctx = new EnchantmentContext(event, healer, stack, level);
                    base.onHeal(ctx, level);
                }
            }
        }
    }

    // order = -1：本档有钉到前面的监听，中央分发仍要排在本档最前
    @SubscribeEvent(order = -1)
    public static void handlePlayerTick(@Nonnull PlayerTickEvent.Pre event) {
        if (event.getEntity().level().isClientSide) return;

        Player player = event.getEntity();

        if (!player.isAlive()) return;

        PlayerEquipmentCache cache = PLAYER_TICK_CACHE.computeIfAbsent(
                player.getUUID(), k -> new PlayerEquipmentCache());

        List<TickEnchantmentEntry> entries = cache.getOrRescan(player);

        if (entries.isEmpty()) return;

        for (TickEnchantmentEntry entry : entries) {
            // 缓存按槽位照实记（等级查询要用），双持去重放在结算这一步
            if (shadowedByOtherHand(player, entry.enchantment, entry.slot, entry.level)) continue;
            EnchantmentContext ctx = new EnchantmentContext(event, player, entry.stack, entry.level);
            entry.enchantment.onPlayerTick(ctx, entry.level);
        }
    }

    // CriticalHitEvent 在 1.20.1 只对玩家触发，怪物攻击不会走到这里，不用另外拦
    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void handleCriticalHit(@Nonnull CriticalHitEvent event) {
        if (event.getEntity().level().isClientSide) return;
        Player player = event.getEntity();
        ItemStack weapon = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (weapon.isEmpty()) return;
        for (Map.Entry<Enchantment, Integer> entry : ownEnchantments(weapon).entrySet()) {
            if (!(entry.getKey() instanceof EnchantmentBase base)) continue;
            if (base.isDisabled()) continue;
            if (!base.worksIn(EquipmentSlot.MAINHAND)) continue;
            int level = base.applyLevelLimit(entry.getValue());
            if (level > 0) {
                EnchantmentContext ctx = new EnchantmentContext(event, player, weapon, level);
                base.onCriticalHit(ctx, level);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(@Nonnull PlayerEvent.PlayerLoggedOutEvent event) {
        PLAYER_TICK_CACHE.remove(event.getEntity().getUUID());
    }

    public static void clearAllCaches() {
        EVENT_CACHE.clear();
        PLAYER_TICK_CACHE.clear();
    }

    public static int getPlayerTickCacheSize() {
        return PLAYER_TICK_CACHE.size();
    }
}
