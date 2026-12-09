package pers.roinflam.carianstyle.visual.client;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import pers.roinflam.carianstyle.network.AoeEffectPacket;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

// 全在客户端主线程访问（网络包经 enqueueWork），用普通 ArrayList 就行；不碰客户端专有的类，网络包类会引用这里，两端都要能加载。
// 特效时长只管演出，和服务端附魔的机制时长无关。
// 红闪的节流在这里只是客户端兜底，源头在服务端 CarianStyleEffects.redLightning 的按实体节流。
// 以后加会大量并发的演出类型，照红闪那样加同位置合并和专用上限，别调大 MAX_ACTIVE：调大上限渲染开销和视觉噪声都涨。
public final class AoeEffectManager {

    // VisualLod 只削单个特效的顶点，削不掉同屏特效多了的固定调用开销，所以上限偏紧
    private static final int MAX_ACTIVE = 40;

    // 基础半径 5 × 1.5，主体直径约 15 格，爆发冲击环（半径 × 1.9）约 28 格。
    // 环的分段数在 segmentsFor 里封顶 72，调这个不会顶点爆炸
    private static final float DEAD_EFFECT_SCALE = 1.5f;

    private static final List<AoeEffect> ACTIVE = new ArrayList<>();

    // 4.5 格内同时有几道闪电本来就糊成一片，挤在一堆的目标收成一道
    private static final double RED_LIGHTNING_MERGE_DIST = 4.5;

    private static final double RED_LIGHTNING_MERGE_DIST_SQR =
            RED_LIGHTNING_MERGE_DIST * RED_LIGHTNING_MERGE_DIST;

    // 红闪单独限：古龙雷击一家就能吃满 MAX_ACTIVE，把同时触发的其他演出挤掉。
    // 视野里能分辨出来的雷本来就只有十几道
    private static final int MAX_RED_LIGHTNING = 12;

    // 合并和上限挡不住同一刻 100 个分散目标各发一包，名额一满每包都在回收最老那道，来回闪。
    // 45ms 约 0.9 刻，压得住单帧爆发，连续落雷也不显得迟滞
    private static final long RED_LIGHTNING_SPAWN_COOLDOWN_MS = 45L;

    // 合并、回收不刷新这个：限速只管多出一道的情况
    private static long lastRedLightningSpawnMs = 0L;

    private AoeEffectManager() {
    }

    // 进度按墙钟算，不跟世界 tick 走，免得取模回绕
    public static final class AoeEffect {
        public final int type;
        public int entityId;
        // 跟随特效每帧由渲染器写回实体的插值位置，实体没了就在这里把剩下的播完
        public double x;
        public double y;
        public double z;
        public final float radius;
        // 红闪合并、回收时会重置 birthMs，外形靠这个种子保持不变
        public final long seed;
        public long birthMs;
        public final long durationMs;

        AoeEffect(int type, int entityId, double x, double y, double z,
                  float radius, long seed, long birthMs, long durationMs) {
            this.type = type;
            this.entityId = entityId;
            this.x = x;
            this.y = y;
            this.z = z;
            this.radius = radius;
            this.seed = seed;
            this.birthMs = birthMs;
            this.durationMs = durationMs;
        }
    }

    public static void spawn(int type, double x, double y, double z, float radius) {
        spawn(type, x, y, z, radius, AoeEffectPacket.NO_ENTITY);
    }

    public static void spawn(int type, double x, double y, double z, float radius, int entityId) {
        spawn(type, x, y, z, radius, entityId, AoeEffectPacket.AUTO_DURATION);
    }

    // 满月的回血时长看持有者有没有暗月（200 或 400 刻），客户端不知道，只能由服务端发下来
    public static void spawn(int type, double x, double y, double z, float radius,
                             int entityId, int durationMs) {
        long now = System.currentTimeMillis();
        if (type == AoeEffectPacket.TYPE_RED_LIGHTNING && tryAbsorbRedLightning(x, y, z, now)) {
            return;
        }
        // 放大后再存，裁剪和渲染都用放大后的半径，不然大花会被误裁
        float scaledRadius = radius * scaleFor(type);
        long duration = (durationMs > 0) ? durationMs : durationFor(type);
        ACTIVE.add(new AoeEffect(type, entityId, x, y, z, scaledRadius, makeSeed(now, x, z), now, duration));
        // 最早那道也最接近消散，丢它最不显眼
        while (ACTIVE.size() > MAX_ACTIVE) {
            ACTIVE.remove(0);
        }
    }

    // 限流时回收最老那道搬过来，不直接丢：那个目标确实挨了雷，这里不出雷和机制对不上
    private static boolean tryAbsorbRedLightning(double x, double y, double z, long now) {
        AoeEffect nearest = null;
        double nearestSqr = Double.MAX_VALUE;
        AoeEffect oldest = null;
        int count = 0;

        for (int i = 0; i < ACTIVE.size(); i++) {
            AoeEffect fx = ACTIVE.get(i);
            if (fx.type != AoeEffectPacket.TYPE_RED_LIGHTNING) {
                continue;
            }
            count++;
            double dx = fx.x - x;
            double dz = fx.z - z;
            double distSqr = dx * dx + dz * dz;
            if (distSqr < nearestSqr) {
                nearestSqr = distSqr;
                nearest = fx;
            }
            if (oldest == null || fx.birthMs < oldest.birthMs) {
                oldest = fx;
            }
        }

        if (nearest != null && nearestSqr <= RED_LIGHTNING_MERGE_DIST_SQR) {
            reseatRedLightning(nearest, x, y, z, now);
            return true;
        }

        boolean overCap = count >= MAX_RED_LIGHTNING;
        boolean tooSoon = (now - lastRedLightningSpawnMs) < RED_LIGHTNING_SPAWN_COOLDOWN_MS;
        if (overCap || tooSoon) {
            if (oldest != null) {
                reseatRedLightning(oldest, x, y, z, now);
                return true;
            }
            // 一道红闪都没有时只可能是 tooSoon；上一道刚消失就放行，雷断档比雷太多更怪
        }

        lastRedLightningSpawnMs = now;
        return false;
    }

    // 不换 seed：位置和长相一起换会读成两道雷，反而更闪
    private static void reseatRedLightning(@Nonnull AoeEffect fx, double x, double y, double z, long now) {
        fx.x = x;
        fx.y = y;
        fx.z = z;
        fx.birthMs = now;
    }

    private static long makeSeed(long now, double x, double z) {
        long bits = now * 1099511628211L
                ^ Double.doubleToLongBits(x) * 31
                ^ Double.doubleToLongBits(z) * 17;
        bits ^= (bits >>> 33);
        return bits == 0 ? 0x9E3779B97F4A7C15L : bits;
    }

    // 满月放大会让光池比人大一圈，像站在法阵里；神圣净化是单体命中反馈，放大会被当成 AOE
    private static float scaleFor(int type) {
        switch (type) {
            case AoeEffectPacket.TYPE_SCARLET_BLOOM:
            case AoeEffectPacket.TYPE_FRENZIED_FLAME:
                return DEAD_EFFECT_SCALE;
            default:
                return 1.0f;
        }
    }

    private static long durationFor(int type) {
        switch (type) {
            case AoeEffectPacket.TYPE_CAUSALITY:
                return 1100L;
            case AoeEffectPacket.TYPE_FROST_QUAKE:
                return 1000L;
            case AoeEffectPacket.TYPE_REPULSION:
                return 520L;
            case AoeEffectPacket.TYPE_RED_LIGHTNING:
                return 1400L;
            case AoeEffectPacket.TYPE_MOON_BLESSING:
                // 正常由服务端按回血时长（200 或 400 刻）发下来覆盖这个值。
                // 回退取 10 秒不取 20 秒：时长丢了宁可短，不在满血后还挂着月光
                return 10000L;
            case AoeEffectPacket.TYPE_SACRED_PURGE:
                // 做长了连着打亡灵时前后两次爆闪会叠成一片，看不清打中几下
                return 700L;
            case AoeEffectPacket.TYPE_SCARLET_BLOOM:
                // 1500ms 蓄能（对齐附魔 30 刻的爆发）+ 3900ms 余波；加长只拉长余波，不影响盛放时机
                return 5400L;
            case AoeEffectPacket.TYPE_FRENZIED_FLAME:
                // 同立体花：1500ms 蓄能 + 3900ms 余烬
                return 5400L;
            default:
                return 700L;
        }
    }

    // 蓄能段用绝对时长，总时长怎么调盛放都对齐附魔的爆发。
    // 满月复活是即时生效的，没有前摇要等，走线性
    private static long chargeUpMsFor(int type) {
        switch (type) {
            case AoeEffectPacket.TYPE_SCARLET_BLOOM:
            case AoeEffectPacket.TYPE_FRENZIED_FLAME:
                return 1500L; // 对齐附魔 30tick 第二阶段爆发
            default:
                return 0L;
        }
    }

    // 和渲染器 drawScarletBloom / drawFrenziedFlame 时间轴里的盛放点 0.42 一致，改要两边一起改
    private static float bloomPointFor(int type) {
        switch (type) {
            case AoeEffectPacket.TYPE_SCARLET_BLOOM:
            case AoeEffectPacket.TYPE_FRENZIED_FLAME:
                return 0.42f;
            default:
                return 0f;
        }
    }

    public static float progressFor(AoeEffect fx, long now) {
        long elapsed = now - fx.birthMs;
        if (elapsed <= 0L) {
            return 0f;
        }
        long chargeUp = chargeUpMsFor(fx.type);
        if (chargeUp <= 0L) {
            return clamp01(elapsed / (float) fx.durationMs);
        }
        float bloom = bloomPointFor(fx.type);
        if (elapsed < chargeUp) {
            return bloom * (elapsed / (float) chargeUp);
        }
        long rest = fx.durationMs - chargeUp;
        if (rest <= 0L) {
            return 1f;
        }
        return bloom + (1f - bloom) * clamp01((elapsed - chargeUp) / (float) rest);
    }

    private static float clamp01(float v) {
        if (v < 0f) {
            return 0f;
        }
        return Math.min(v, 1f);
    }

    static void tick(@Nullable Level level) {
        if (level == null) {
            ACTIVE.clear();
            return;
        }
        if (ACTIVE.isEmpty()) {
            return;
        }
        detachDeadBindings(level);
        long now = System.currentTimeMillis();
        ACTIVE.removeIf(fx -> now - fx.birthMs >= fx.durationMs);
    }

    // 要永久解绑，不能每帧判断存活：玩家复活后网络 id 不变（PlayerList.respawn 里 setId 回旧值），按 id 解析的话复活时特效又会吸回去跟着跑。
    // 满月演出期间被补刀打死也一样，月光留在倒下的地方播完。
    private static void detachDeadBindings(@Nonnull Level level) {
        for (int i = 0; i < ACTIVE.size(); i++) {
            AoeEffect fx = ACTIVE.get(i);
            if (fx.entityId == AoeEffectPacket.NO_ENTITY) {
                continue;
            }
            Entity bound = level.getEntity(fx.entityId);
            if (bound == null || !bound.isAlive()) {
                fx.entityId = AoeEffectPacket.NO_ENTITY;
            }
        }
    }

    public static List<AoeEffect> getActive() {
        return ACTIVE;
    }

    public static void clear() {
        ACTIVE.clear();
        lastRedLightningSpawnMs = 0L;
    }
}
