package pers.roinflam.carianstyle.visual.effect;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.network.AoeEffectPacket;
import pers.roinflam.carianstyle.network.VisualNetwork;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// 新演出起一个能看出画什么的方法名，别靠参数值选演出：以前靠 ParticleOptions 选，冻结地震因此又手动发了一遍同类型的包，冰爆叠着播了两份。
// 只在服务端调，调用方自己判 instanceof ServerLevel。一瞬间的反馈用定点，锁死坐标才有打击感；持续几秒的状态用跟随，不然人会跑出自己的光柱。
// 机制时长会变的演出要用 send 的 durationMs 把实际时长发下去，比如满月月华带不带暗月是 20 秒或 10 秒，客户端不知道。
// 龙雷两级节流各管各的：按实体的视觉节流只挡维克的龙雷同目标连发，对 5 tick 一次的古龙雷击故意不起作用；古龙雷击省在雷声上，按网格加维度分桶。
public final class CarianStyleEffects {

    // 要大于所有 AOE 演出的最大视觉半径：最大的猩红立体花 5 × 1.5 = 7.5，爆发冲击环再 × 1.9 约 14 格
    public static final double BROADCAST_RANGE = 64.0;

    public static final float GENERIC_RADIUS = 3.0f;

    // 渲染时 AoeEffectManager.scaleFor 还会再放大 1.5 倍，癫火扩散同理
    public static final float SCARLET_BLOOM_RADIUS = 5.0f;

    public static final float FRENZIED_FLAME_RADIUS = 5.0f;

    public static final float REPULSION_RADIUS = 2.4f;

    public static final float RED_LIGHTNING_RADIUS = 4.5f;

    // 光池比人形大一圈，像被月光笼罩，不像站在一个大法阵里
    public static final float MOON_BLESSING_RADIUS = 3.5f;

    // 单体技的命中反馈，做大了会被看成 AOE
    public static final float SACRED_PURGE_RADIUS = 2.2f;

    public static final int MILLIS_PER_TICK = 50;

    // 古龙雷击是 SynchronizationTask(40, 5)，同一目标 5 tick 一次；取 3 留余量，等于 5 就卡在边界上，tick 一抖或那边周期一改就砍掉一半落雷。
    // 也不能大于 5，那样会砍古龙雷击的真实落雷；这一级只挡维克的龙雷高攻速下同目标连发
    public static final int RED_LIGHTNING_THROTTLE_TICKS = 3;

    // 伤害、死亡事件都在主线程，用 ConcurrentHashMap 是防混合端跨线程调
    private static final Map<Integer, Long> RED_LIGHTNING_LAST_TICK = new ConcurrentHashMap<>();

    // 古龙雷击每 5 tick 一波，取 3 让每波最多播一组雷声；100 个目标时音效包从约 400/秒降到约 40/秒，20 道雷同时响本来也只是把音量叠满。
    // 调小更吵更费包，调大密集落雷时像没声音
    public static final int RED_LIGHTNING_SOUND_THROTTLE_TICKS = 3;

    // 古龙雷击搜索半径 60 格，一次触发的落点都在相邻一两个网格里，同场战斗共用配额；不做成全局一个值，世界两端的两场战斗才不互相抢
    private static final int SOUND_GRID_SIZE = 64;

    // 用右移不用除法：整数除法向零取整，-1 和 +1 会落进同一格
    private static final int SOUND_GRID_SHIFT = 6;

    private static final Map<Long, Long> RED_LIGHTNING_SOUND_LAST_TICK = new ConcurrentHashMap<>();

    private static final float THUNDER_VOLUME = 0.8f;
    private static final float THUNDER_PITCH_BASE = 0.9f;
    private static final float THUNDER_PITCH_RANGE = 0.2f;
    private static final float IMPACT_VOLUME = 0.5f;
    private static final float IMPACT_PITCH_BASE = 1.0f;
    private static final float IMPACT_PITCH_RANGE = 0.2f;

    // 古龙雷击一次最多 100 个目标，稳态下条目到不了这个量级；清理摊在写入路径上，不另注册 tick 事件
    private static final int THROTTLE_SWEEP_THRESHOLD = 128;

    private static final int THROTTLE_EXPIRY_MULTIPLIER = 8;

    private CarianStyleEffects() {
    }

    // radius 传附魔的实际作用半径，看到多大就打多大
    public static void causality(@Nonnull ServerLevel level, @Nonnull Entity center, float radius) {
        causality(level, center.getX(), center.getY(), center.getZ(), radius);
    }

    public static void causality(@Nonnull ServerLevel level, double x, double y, double z, float radius) {
        send(level, null, x, y, z, radius, AoeEffectPacket.TYPE_CAUSALITY);
    }

    public static void frostQuake(@Nonnull ServerLevel level, @Nonnull Entity center, float radius) {
        frostQuake(level, center.getX(), center.getY(), center.getZ(), radius);
    }

    public static void frostQuake(@Nonnull ServerLevel level, double x, double y, double z, float radius) {
        send(level, null, x, y, z, radius, AoeEffectPacket.TYPE_FROST_QUAKE);
    }

    public static void repulsion(@Nonnull ServerLevel level, @Nonnull Entity center) {
        repulsion(level, center.getX(), center.getY(), center.getZ(), REPULSION_RADIUS);
    }

    public static void repulsion(@Nonnull ServerLevel level, double x, double y, double z) {
        repulsion(level, x, y, z, REPULSION_RADIUS);
    }

    public static void repulsion(@Nonnull ServerLevel level, double x, double y, double z, float radius) {
        send(level, null, x, y, z, radius, AoeEffectPacket.TYPE_REPULSION);
    }

    // 视觉和雷声两级节流各自独立，视觉被拦时雷声照样可能播，反过来也一样：密集落雷时每个目标身上都看得见雷，只听到稀疏的几声。
    // 原来用的 LightningBolt（setVisualOnly）自带雷声，换成自绘红闪后雷声得自己补
    public static void redLightningStrike(@Nonnull ServerLevel level, @Nonnull Entity target) {
        redLightningStrike(level, target, RED_LIGHTNING_RADIUS);
    }

    public static void redLightningStrike(@Nonnull ServerLevel level, @Nonnull Entity target, float radius) {
        double x = target.getX();
        double y = target.getY();
        double z = target.getZ();
        long gameTime = level.getGameTime();

        if (shouldEmitRedLightning(target.getId(), gameTime)) {
            redLightning(level, x, y, z, radius);
        }
        if (shouldEmitRedLightningSound(level, x, z, gameTime)) {
            playRedLightningSound(level, x, y, z);
        }
    }

    // 不带雷声，要完整雷击用 redLightningStrike
    public static void redLightning(@Nonnull ServerLevel level, @Nonnull Entity target) {
        if (!shouldEmitRedLightning(target.getId(), level.getGameTime())) {
            return;
        }
        redLightning(level, target.getX(), target.getY(), target.getZ(), RED_LIGHTNING_RADIUS);
    }

    public static void redLightning(@Nonnull ServerLevel level, @Nonnull Entity target, float radius) {
        if (!shouldEmitRedLightning(target.getId(), level.getGameTime())) {
            return;
        }
        redLightning(level, target.getX(), target.getY(), target.getZ(), radius);
    }

    // 不节流，只给固定坐标连续劈的场景用；对着生物反复劈用 redLightningStrike。
    // 客户端有合并、上限、限速兜底，狂发也打不崩，只是白费带宽
    public static void redLightning(@Nonnull ServerLevel level, double x, double y, double z) {
        redLightning(level, x, y, z, RED_LIGHTNING_RADIUS);
    }

    public static void redLightning(@Nonnull ServerLevel level, double x, double y, double z, float radius) {
        send(level, null, x, y, z, radius, AoeEffectPacket.TYPE_RED_LIGHTNING);
    }

    public static void redLightningSound(@Nonnull ServerLevel level, double x, double y, double z) {
        if (!shouldEmitRedLightningSound(level, x, z, level.getGameTime())) {
            return;
        }
        playRedLightningSound(level, x, y, z);
    }

    private static void playRedLightningSound(@Nonnull ServerLevel level, double x, double y, double z) {
        level.playSound(null, x, y, z,
                SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER,
                THUNDER_VOLUME, THUNDER_PITCH_BASE + level.random.nextFloat() * THUNDER_PITCH_RANGE);
        level.playSound(null, x, y, z,
                SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.WEATHER,
                IMPACT_VOLUME, IMPACT_PITCH_BASE + level.random.nextFloat() * IMPACT_PITCH_RANGE);
    }

    // 放行时顺便登记时间戳，外面查一次就算发过一次
    public static boolean shouldEmitRedLightning(int entityId, long gameTime) {
        Long last = RED_LIGHTNING_LAST_TICK.get(entityId);
        if (last != null && isWithin(gameTime, last, RED_LIGHTNING_THROTTLE_TICKS)) {
            return false;
        }
        if (RED_LIGHTNING_LAST_TICK.size() > THROTTLE_SWEEP_THRESHOLD) {
            sweep(RED_LIGHTNING_LAST_TICK, gameTime, RED_LIGHTNING_THROTTLE_TICKS);
        }
        RED_LIGHTNING_LAST_TICK.put(entityId, gameTime);
        return true;
    }

    public static boolean shouldEmitRedLightningSound(@Nonnull ServerLevel level,
                                                      double x, double z, long gameTime) {
        long key = soundGridKey(level, x, z);
        Long last = RED_LIGHTNING_SOUND_LAST_TICK.get(key);
        if (last != null && isWithin(gameTime, last, RED_LIGHTNING_SOUND_THROTTLE_TICKS)) {
            return false;
        }
        if (RED_LIGHTNING_SOUND_LAST_TICK.size() > THROTTLE_SWEEP_THRESHOLD) {
            sweep(RED_LIGHTNING_SOUND_LAST_TICK, gameTime, RED_LIGHTNING_SOUND_THROTTLE_TICKS);
        }
        RED_LIGHTNING_SOUND_LAST_TICK.put(key, gameTime);
        return true;
    }

    // 维度要参与混合，不然主世界的战斗会吃掉下界的雷声配额
    private static long soundGridKey(@Nonnull ServerLevel level, double x, double z) {
        long gx = ((long) Math.floor(x)) >> SOUND_GRID_SHIFT;
        long gz = ((long) Math.floor(z)) >> SOUND_GRID_SHIFT;
        long dim = level.dimension().location().hashCode() & 0xFFFFFFFFL;
        long key = gx * 0x9E3779B97F4A7C15L;
        key ^= gz * 0xC2B2AE3D27D4EB4FL;
        key ^= dim * 0x165667B19E3779F9L;
        return key;
    }

    // 换存档、回退、/time set 之后 gameTime 可能变小，差值为负一律放行，不然节流永久卡死
    private static boolean isWithin(long gameTime, long last, int ticks) {
        long diff = gameTime - last;
        return diff >= 0L && diff < ticks;
    }

    // gameTime 变小时差值为负，也当过期清掉，不然旧条目永远留在表里
    private static <K> void sweep(@Nonnull Map<K, Long> table, long gameTime, int ticks) {
        long expiry = (long) ticks * THROTTLE_EXPIRY_MULTIPLIER;
        Iterator<Map.Entry<K, Long>> it = table.entrySet().iterator();
        while (it.hasNext()) {
            long diff = gameTime - it.next().getValue();
            if (diff < 0L || diff > expiry) {
                it.remove();
            }
        }
    }

    public static void clearRedLightningThrottle() {
        RED_LIGHTNING_LAST_TICK.clear();
        RED_LIGHTNING_SOUND_LAST_TICK.clear();
    }

    // durationTicks 要传附魔里算出的实际回血时长：带不带暗月是 400 或 200 tick，客户端不知道，写死最长的话不带暗月时月光会多挂 10 秒。
    // 渲染器按这个时长换回绝对秒数，长短两版动画速度一样
    public static void moonBlessing(@Nonnull ServerLevel level, @Nonnull LivingEntity holder,
                                    int durationTicks) {
        moonBlessing(level, holder, holder.getX(), holder.getY(), holder.getZ(),
                MOON_BLESSING_RADIUS, durationTicks * MILLIS_PER_TICK);
    }

    public static void moonBlessing(@Nonnull ServerLevel level, @Nullable Entity holder,
                                    double x, double y, double z, float radius, int durationMs) {
        send(level, holder, x, y, z, radius, AoeEffectPacket.TYPE_MOON_BLESSING, durationMs);
    }

    // 只在命中亡灵时调：对非亡灵是 -80% 伤害，这时放净化特效会让人以为打出了强力一击
    public static void sacredPurge(@Nonnull ServerLevel level, @Nonnull LivingEntity victim) {
        sacredPurge(level, victim.getX(), victim.getY(), victim.getZ(), SACRED_PURGE_RADIUS);
    }

    public static void sacredPurge(@Nonnull ServerLevel level, double x, double y, double z, float radius) {
        send(level, null, x, y, z, radius, AoeEffectPacket.TYPE_SACRED_PURGE);
    }

    // 前 1500ms（30 tick）的蓄能段盖住猩红罗妮亚拉取无敌的前摇，1500ms 处爆发，和第二阶段伤害同步。
    // 所以要在附魔触发的当下调，放进延迟任务时序就错开了
    public static void scarletBloom(@Nonnull ServerLevel level, @Nullable Entity holder,
                                    double x, double y, double z) {
        scarletBloom(level, holder, x, y, z, SCARLET_BLOOM_RADIUS);
    }

    public static void scarletBloom(@Nonnull ServerLevel level, @Nullable Entity holder,
                                    double x, double y, double z, float radius) {
        send(level, holder, x, y, z, radius, AoeEffectPacket.TYPE_SCARLET_BLOOM);
    }

    public static void scarletBloom(@Nonnull ServerLevel level, @Nonnull LivingEntity holder) {
        scarletBloom(level, holder, holder.getX(), holder.getY(), holder.getZ(), SCARLET_BLOOM_RADIUS);
    }

    // 时间轴和 scarletBloom 一样，1500ms 处爆发，同样要在触发当下调
    public static void frenziedFlame(@Nonnull ServerLevel level, @Nullable Entity holder,
                                     double x, double y, double z) {
        frenziedFlame(level, holder, x, y, z, FRENZIED_FLAME_RADIUS);
    }

    public static void frenziedFlame(@Nonnull ServerLevel level, @Nullable Entity holder,
                                     double x, double y, double z, float radius) {
        send(level, holder, x, y, z, radius, AoeEffectPacket.TYPE_FRENZIED_FLAME);
    }

    public static void frenziedFlame(@Nonnull ServerLevel level, @Nonnull LivingEntity holder) {
        frenziedFlame(level, holder, holder.getX(), holder.getY(), holder.getZ(), FRENZIED_FLAME_RADIUS);
    }

    public static void generic(@Nonnull ServerLevel level, @Nonnull Entity center, float radius) {
        send(level, null, center.getX(), center.getY(), center.getZ(), radius, AoeEffectPacket.TYPE_GENERIC);
    }

    public static void generic(@Nonnull ServerLevel level, double x, double y, double z, float radius) {
        send(level, null, x, y, z, radius, AoeEffectPacket.TYPE_GENERIC);
    }

    // 下面三个只是转发到 CarianStyleCombatArtEffects，列在这里好一处查全
    public static void iaiSlash(@Nonnull ServerLevel level, @Nonnull LivingEntity holder) {
        CarianStyleCombatArtEffects.iaiSlash(level, holder);
    }

    // 附魔的 AOE 半径改了，要换 CarianStyleCombatArtEffects 带 radius 的重载传新值，不然视觉和判定对不上
    public static void spinSlash(@Nonnull ServerLevel level, @Nonnull LivingEntity holder) {
        CarianStyleCombatArtEffects.spinSlash(level, holder);
    }

    public static void prayerStrike(@Nonnull ServerLevel level, @Nonnull LivingEntity holder) {
        CarianStyleCombatArtEffects.prayerStrike(level, holder);
    }

    public static void send(@Nonnull ServerLevel level, @Nullable Entity holder,
                            double x, double y, double z, float radius, int type) {
        send(level, holder, x, y, z, radius, type, AoeEffectPacket.AUTO_DURATION);
    }

    public static void send(@Nonnull ServerLevel level, @Nullable Entity holder,
                            double x, double y, double z, float radius, int type, int durationMs) {
        int entityId = (holder == null) ? AoeEffectPacket.NO_ENTITY : holder.getId();
        VisualNetwork.sendToNearby(level, x, y, z, BROADCAST_RANGE,
                new AoeEffectPacket(type, x, y, z, radius, entityId, durationMs));
    }
}
