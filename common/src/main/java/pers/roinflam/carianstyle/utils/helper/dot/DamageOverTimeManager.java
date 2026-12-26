package pers.roinflam.carianstyle.utils.helper.dot;

import it.unimi.dsi.fastutil.objects.Reference2FloatMap;
import it.unimi.dsi.fastutil.objects.Reference2FloatOpenHashMap;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import pers.roinflam.carianstyle.event.LivingDeathEvent;
import pers.roinflam.carianstyle.mixin.accessor.DamageSourceInvoker;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.enchantment.recollect.EnchantmentTimeReversal;
import pers.roinflam.carianstyle.utils.util.DamageSourceUtil;
import pers.roinflam.carianstyle.utils.util.EntityLivingUtil;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BiFunction;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.ServerTickEvent;

// 自损 DoT 的致死一击走 hurt()，第三方才看得到完整事件链和死因；对敌的仍直接处决：伤害源带攻击者，进管线会让他的攻击类附魔按 10 倍最大生命再结算一遍。
// 这一击挂上无视无敌、冷却、护甲、效果、盾牌，和 /kill 一样谁也拦不住，谁会死不变；没走到死亡判定就退回 kill，死亡被取消（复活类）不补刀。
// 玩家同一 tick 的扣血合并成一次 setHealth：CraftBukkit 系服务端每次 setHealth 都重建全属性同步包；处决前先把虚拟血量落地。
// 这里扣血不走 hurt()，普拉顿桑克斯回溯的无敌拦不到，回溯期间条目照走时间，但不扣血、不处决。
@EventBusSubscriber
public class DamageOverTimeManager {

    // 只在服务端主线程 ServerTick START 里遍历修改，不用并发容器
    private static final List<DoTEntry> ACTIVE_DOTS = new ArrayList<>(256);

    // 新条目一律先进这里，ServerTick 里再并进 ACTIVE_DOTS：伤害监听可能同时跑在几个维度线程上，
    // 遍历中处决发的死亡事件里也可能又调 apply
    private static final Queue<DoTEntry> PENDING = new ConcurrentLinkedQueue<>();

    private static boolean iterating = false;

    // 和出血、切腹的致死一击取同一个值：压得过吸收和各种百分比减伤，又不像 Float.MAX_VALUE 那样在后续乘算里变成无穷大
    private static final float SELF_LETHAL_DAMAGE_MULTIPLIER = 10.0f;

    // 只在 killThroughDamagePipeline 调 hurt() 期间非 null，onLivingDeath 靠它判断这一击有没有走到死亡判定
    @Nullable
    private static LivingEntity lethalTarget = null;

    /**
     * {@link #lethalTarget} 在这一击里是否触发过 {@code LivingDeathEvent}（被取消也算）
     */
    private static boolean lethalDeathPosted = false;

    @Nullable
    private static DamageSource lethalSource = null;

    // 只在 onServerTick 遍历期间有内容，处决前和遍历结束时由 flushMergedHealth 落地并清空
    private static final Reference2FloatOpenHashMap<LivingEntity> MERGED_HEALTH = new Reference2FloatOpenHashMap<>();

    public static void applyLinear(@Nonnull LivingEntity target, float damagePerTick,
                                   int durationTicks, int initialDelay,
                                   @Nonnull DamageSource source, boolean canKill) {
        applyLinear(target, damagePerTick, durationTicks, initialDelay, source, canKill, null);
    }

    // 打了标签的条目才能被 getRemainingDamage 按来源查到；标签用附魔自己的常量，比如 EnchantmentWarrior.DOT_TAG
    public static void applyLinear(@Nonnull LivingEntity target, float damagePerTick,
                                   int durationTicks, int initialDelay,
                                   @Nonnull DamageSource source, boolean canKill,
                                   @Nullable String tag) {
        DoTEntry entry = new DoTEntry(target, damagePerTick, durationTicks, initialDelay, source, canKill, null, tag, false);
        addEntry(entry);
    }

    // 攻击者给自己挂的反噬，致死那一击走原版伤害管线。
    // 伤害源要传不带实体的（如 NewDamageSource.epilepsyFire(level)），带攻击者的进伤害管线会触发他的攻击类附魔。
    public static void applySelfLinear(@Nonnull LivingEntity holder, float damagePerTick,
                                       int durationTicks, int initialDelay,
                                       @Nonnull DamageSource source) {
        DoTEntry entry = new DoTEntry(holder, damagePerTick, durationTicks, initialDelay, source, true, null, null, true);
        addEntry(entry);
    }

    public static void applyScaling(@Nonnull LivingEntity target, float baseDamagePerTick,
                                    int durationTicks, int initialDelay,
                                    @Nonnull DamageSource source, boolean canKill,
                                    @Nonnull BiFunction<Float, Integer, Float> scalingFunction) {
        applyScaling(target, baseDamagePerTick, durationTicks, initialDelay, source, canKill, scalingFunction, null);
    }

    // getRemainingDamage 对这类条目只能按基础速率估算，要精确的剩余量就用 applyLinear
    public static void applyScaling(@Nonnull LivingEntity target, float baseDamagePerTick,
                                    int durationTicks, int initialDelay,
                                    @Nonnull DamageSource source, boolean canKill,
                                    @Nonnull BiFunction<Float, Integer, Float> scalingFunction,
                                    @Nullable String tag) {
        DoTEntry entry = new DoTEntry(target, baseDamagePerTick, durationTicks, initialDelay, source, canKill, scalingFunction, tag, false);
        addEntry(entry);
    }

    // 命中附加的燃烧走这里，[burning] refreshInsteadOfStack 打开后同一个人用同一附魔烧同一目标只留最新一份。
    // owner 单独传：癫火的伤害源不带攻击者。反噬自己的那份 owner 和 target 是同一个。
    public static void applyBurning(@Nonnull String burningId, @Nonnull LivingEntity owner, @Nonnull LivingEntity target,
                                    float damagePerTick, int durationTicks, int initialDelay,
                                    @Nonnull DamageSource source,
                                    @Nullable BiFunction<Float, Integer, Float> scalingFunction) {
        DoTEntry entry = new DoTEntry(target, damagePerTick, durationTicks, initialDelay, source, true, scalingFunction, null, owner == target);
        entry.burningId = burningId;
        entry.ownerId = owner.getId();
        addEntry(entry);
    }

    // 初始延迟期内的条目也算：伤害虽然还没开始扣，HUD 要在延迟期就显示出来，不然数字会凭空跳出来。
    // 只在服务端主线程调；用下标遍历，onServerTick 遍历期间被调到也不会抛 ConcurrentModificationException。
    public static float getRemainingDamage(@Nonnull LivingEntity target, @Nonnull String tag) {
        int targetId = target.getId();
        float total = 0f;
        for (int i = 0; i < ACTIVE_DOTS.size(); i++) {
            DoTEntry dot = ACTIVE_DOTS.get(i);
            if (dot.targetId == targetId && tag.equals(dot.tag)) {
                total += dot.remainingDamage();
            }
        }
        // 待添加队列里的条目同样算数：它们是本 tick 刚注册的，
        // 漏掉会让 HUD 在受击后的第一次轮询少显示一截
        for (DoTEntry dot : PENDING) {
            if (dot.targetId == targetId && tag.equals(dot.tag)) {
                total += dot.remainingDamage();
            }
        }
        return total;
    }

    public static void clearEntity(@Nonnull LivingEntity target) {
        int targetId = target.getId();
        ACTIVE_DOTS.removeIf(dot -> dot.targetId == targetId);
        PENDING.removeIf(dot -> dot.targetId == targetId);
    }

    public static void clearAll() {
        ACTIVE_DOTS.clear();
        PENDING.clear();
    }

    public static int getActiveCount() {
        return ACTIVE_DOTS.size();
    }

    public static String getStats() {
        return String.format("[DoT管理器] 活跃: %d | 待添加: %d", ACTIVE_DOTS.size(), PENDING.size());
    }

    private static void addEntry(@Nonnull DoTEntry entry) {
        PENDING.add(entry);
    }

    private static void drainPending() {
        DoTEntry dot;
        while ((dot = PENDING.poll()) != null) {
            if (!ConfigLoader.refreshBurning || !replaceBurning(dot)) {
                ACTIVE_DOTS.add(dot);
            }
        }
    }

    private static boolean sameBurning(DoTEntry incoming, DoTEntry old) {
        return old.target == incoming.target && old.ownerId == incoming.ownerId && incoming.burningId.equals(old.burningId);
    }

    private static boolean replaceBurning(@Nonnull DoTEntry dot) {
        if (dot.burningId == null) {
            return false;
        }
        int first = -1;
        boolean duplicates = false;
        int delay = dot.remainingDelay;
        DoTEntry strongest = dot;
        for (int i = 0; i < ACTIVE_DOTS.size(); i++) {
            DoTEntry old = ACTIVE_DOTS.get(i);
            if (!sameBurning(dot, old)) {
                continue;
            }
            if (first < 0) {
                first = i;
            } else {
                duplicates = true;
            }
            // 高频命中不能把首次扣血一直往后推。同一刻的多段伤害只取最大值。
            delay = Math.min(delay, old.remainingDelay);
            if (!old.ticked && old.baseDamagePerTick >= strongest.baseDamagePerTick) {
                strongest = old;
            }
        }
        if (first < 0) {
            return false;
        }
        // 热加载前按叠加规则留下的多份燃烧，在下一次命中时一起替换。
        if (duplicates) {
            ACTIVE_DOTS.subList(first + 1, ACTIVE_DOTS.size()).removeIf(old -> sameBurning(dot, old));
        }
        strongest.remainingDelay = delay;
        ACTIVE_DOTS.set(first, strongest);
        return true;
    }

    @SubscribeEvent
    public static void onServerTick(@Nonnull ServerTickEvent.Pre event) {

        if (ACTIVE_DOTS.isEmpty() && PENDING.isEmpty()) {
            return;
        }

        drainPending();

        iterating = true;
        try {
            Iterator<DoTEntry> iterator = ACTIVE_DOTS.iterator();
            while (iterator.hasNext()) {
                DoTEntry dot = iterator.next();
                if (dot.tick()) {
                    iterator.remove();
                }
            }
        } finally {
            try {
                flushMergedHealth();
            } finally {
                iterating = false;
            }
        }

        drainPending();
    }

    // 出异常也要清空，否则下一 tick 会拿过期的虚拟血量接着算
    private static void flushMergedHealth() {
        if (MERGED_HEALTH.isEmpty()) {
            return;
        }
        try {
            for (Reference2FloatMap.Entry<LivingEntity> e : MERGED_HEALTH.reference2FloatEntrySet()) {
                e.getKey().setHealth(e.getFloatValue());
            }
        } finally {
            MERGED_HEALTH.clear();
        }
    }

    // LOWEST 且收已取消的事件：复活类监听取消了死亡也照样记上，被复活的不会再被补刀
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onLivingDeath(@Nonnull LivingDeathEvent event) {
        if (lethalTarget != null && event.getEntity() == lethalTarget) {
            lethalDeathPosted = true;
        }
    }

    // 标签挂在伤害源副本上，不动原对象：退回 EntityLivingUtil.kill 时死亡事件里的伤害源和原来一样
    private static void killThroughDamagePipeline(@Nonnull LivingEntity target, @Nonnull DamageSource source) {
        DamageSource lethal = DamageSourceInvoker.carianstyle$create(source.typeHolder(), source.getDirectEntity(),
                source.getEntity(), source.sourcePositionRaw());
        DamageSourceUtil.setBypassesInvulnerability(lethal);
        DamageSourceUtil.setBypassesCooldown(lethal);
        DamageSourceUtil.setBypassesArmor(lethal);
        DamageSourceUtil.setBypassesEffects(lethal);
        DamageSourceUtil.setBypassesShield(lethal);

        lethalTarget = target;
        lethalSource = lethal;
        lethalDeathPosted = false;
        try {
            target.hurt(lethal, target.getMaxHealth() * SELF_LETHAL_DAMAGE_MULTIPLIER);
        } finally {
            lethalTarget = null;
            lethalSource = null;
            discardEntriesFrom(lethal);
        }

        // 没走到死亡判定（被取消 / 被减到不致命 / 免疫这类伤害）：按原来的方式处决，结果不变
        if (!lethalDeathPosted && target.isAlive()) {
            EntityLivingUtil.kill(target, source);
        }
    }

    // 这一击挂着无视无敌，免伤附魔不会介入；死亡触发类附魔（洛尼亚）在直接处决时一直会触发，要靠这个认出这一击，别当成 /kill 跳过
    public static boolean isSelfLethalBlow(@Nullable DamageSource source) {
        return source != null && source == lethalSource;
    }

    // 受击侧附魔会把这一击转成持续伤害（战士），伤害源就是这个副本；留着的话被复活的持有者会被 10 倍最大生命折算出的残留伤害再杀一次。
    // 这一击发生在 onServerTick 遍历期间，新条目都还在 PENDING 里。
    private static void discardEntriesFrom(@Nonnull DamageSource lethal) {
        PENDING.removeIf(dot -> dot.source == lethal);
        if (!iterating) {
            ACTIVE_DOTS.removeIf(dot -> dot.source == lethal);
        }
    }

    private static class DoTEntry {
        final int targetId;
        final LivingEntity target;
        final float baseDamagePerTick;
        final DamageSource source;
        final boolean canKill;
        @Nullable
        final BiFunction<Float, Integer, Float> scalingFunction;
        @Nullable
        final String tag;
        final boolean selfInflicted;

        @Nullable
        String burningId;
        int ownerId;
        boolean ticked;

        int remainingDelay;
        int remainingTicks;
        int elapsedDamageTicks;

        DoTEntry(@Nonnull LivingEntity target, float baseDamagePerTick, int durationTicks,
                 int initialDelay, @Nonnull DamageSource source, boolean canKill,
                 @Nullable BiFunction<Float, Integer, Float> scalingFunction,
                 @Nullable String tag, boolean selfInflicted) {
            this.targetId = target.getId();
            this.target = target;
            this.baseDamagePerTick = baseDamagePerTick;
            this.remainingDelay = initialDelay;
            this.remainingTicks = durationTicks;
            this.source = source;
            this.canKill = canKill;
            this.scalingFunction = scalingFunction;
            this.tag = tag;
            this.selfInflicted = selfInflicted;
            this.elapsedDamageTicks = 0;
        }

        float remainingDamage() {
            if (remainingTicks <= 0 || baseDamagePerTick <= 0f) {
                return 0f;
            }
            return baseDamagePerTick * remainingTicks;
        }

        boolean tick() {
            ticked = true;

            // 本次遍历里已经合并扣过血的玩家，血量以虚拟血量为准
            boolean merged = MERGED_HEALTH.containsKey(target);
            float health = merged ? MERGED_HEALTH.getFloat(target) : target.getHealth();

            if (target.isRemoved() || !(merged ? health > 0.0F : target.isAlive())) {
                return true;
            }

            if (remainingDelay > 0) {
                remainingDelay--;
                return false;
            }

            if (remainingTicks <= 0) {
                return true;
            }

            remainingTicks--;
            elapsedDamageTicks++;

            // 回溯期间不扣血，时间照走
            if (EnchantmentTimeReversal.isReversing(target)) {
                return false;
            }

            float damage;
            if (scalingFunction != null) {
                damage = scalingFunction.apply(baseDamagePerTick, elapsedDamageTicks);
            } else {
                damage = baseDamagePerTick;
            }

            if (damage <= 0) {
                return false;
            }

            if (canKill && health - damage * 2 <= 0) {
                // 处决会发死亡事件，先把所有虚拟血量落地，各方读到的血量和逐条扣时一样
                flushMergedHealth();
                if (selfInflicted) {
                    killThroughDamagePipeline(target, source);
                } else {
                    EntityLivingUtil.kill(target, source);
                }
                return true;
            } else if (target instanceof Player && EntityLivingUtil.isPlainSetHealth(target)) {
                // 与 damageHealthDirectly → setHealth 同一公式：max(0, 血量 - 伤害) 再夹到 [0, 最大生命]
                MERGED_HEALTH.put(target, Mth.clamp(Math.max(0.0F, health - damage), 0.0F, target.getMaxHealth()));
            } else {
                if (merged) {
                    flushMergedHealth();
                }
                EntityLivingUtil.damageHealthDirectly(target, damage);
            }

            return false;
        }
    }
}
