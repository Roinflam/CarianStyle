package pers.roinflam.carianstyle.visual.client;

import pers.roinflam.carianstyle.network.CombatArtEffectPacket;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;

// 都在客户端主线程上访问（网络包经 enqueueWork，tick 和渲染也在主线程），所以用普通 ArrayList。坐标创建后固定，不跟实体：刀光是挥出那一瞬留在空间里的痕迹。
// 血刃、挥石、黄金律法每次攻击都触发，高攻速时会顶满上限、把最早的特效挤掉，所以这几类在 MERGE_DIST 内只续命不新建，见 shouldMerge。
// 上限不要再往上调：再挤就给单个类型加专用上限，放宽总量只会让远处看不清的刀光吃填充率。
public final class CombatArtEffectManager {

    private static final int MAX_ACTIVE = 48;

    // 同一实体 0.6~0.8 秒内一般挪不到半格，两个实体至少隔开碰撞箱之和（0.6 格以上）。
    // 调大会让贴身的两名玩家共用一道特效，调小合并就失效
    private static final double MERGE_DIST = 1.2;

    private static final double MERGE_DIST_SQR = MERGE_DIST * MERGE_DIST;

    // 附魔每 2 刻（100ms）一段，单道刀光要短到只叠几段，连斩才读得出一道接一道，长了就糊成一团
    private static final long WATERFOWL_DURATION_MS = 380L;

    // 等于 EnchantmentParry.onLivingAttack 里反击加成的有效期 10 刻：准星收缩是倒计时，播完要正好是窗口关上的时候，那边的 10 改了这里要一起改
    private static final long PARRY_WINDOW_DURATION_MS = 500L;

    private static final List<CombatArtEffect> ACTIVE = new ArrayList<>();

    private CombatArtEffectManager() {
    }

    // 进度按墙钟算不按世界 tick，TPS 波动时刀光才不会忽快忽慢
    public static final class CombatArtEffect {
        public final int type;
        public final double x;
        public final double y;
        public final double z;
        public final float radius;
        public final float baseAngle;
        // 同位置合并时会重置，所以不是 final
        public long birthMs;
        public final long durationMs;

        CombatArtEffect(int type, double x, double y, double z,
                        float radius, float baseAngle, long birthMs, long durationMs) {
            this.type = type;
            this.x = x;
            this.y = y;
            this.z = z;
            this.radius = radius;
            this.baseAngle = baseAngle;
            this.birthMs = birthMs;
            this.durationMs = durationMs;
        }
    }

    public static void spawn(int type, double x, double y, double z, float radius, float yaw) {
        long now = System.currentTimeMillis();
        if (shouldMerge(type) && tryMerge(type, x, y, z, now)) {
            return;
        }
        ACTIVE.add(new CombatArtEffect(type, x, y, z, radius, toBaseAngle(yaw), now, durationFor(type)));
        while (ACTIVE.size() > MAX_ACTIVE) {
            ACTIVE.remove(0);
        }
    }

    // 只放一次普通攻击就稳定触发的类型，靠概率、冲刺、举盾、击杀触发的不放。
    // 水鸟乱舞这类靠多道错相叠加的绝不能放进来，合并了就只剩一道刀光
    private static boolean shouldMerge(int type) {
        switch (type) {
            case CombatArtEffectPacket.TYPE_BLOOD_BLADE:
            case CombatArtEffectPacket.TYPE_GOLDEN_LAW:
            case CombatArtEffectPacket.TYPE_WAVE_STONE:
                return true;
            default:
                return false;
        }
    }

    // 不改坐标和朝向：同一实体反复触发时本来就几乎不变，改了反而让特效在两次之间跳一下
    private static boolean tryMerge(int type, double x, double y, double z, long now) {
        for (int i = 0; i < ACTIVE.size(); i++) {
            CombatArtEffect fx = ACTIVE.get(i);
            if (fx.type != type) {
                continue;
            }
            double dx = fx.x - x;
            double dy = fx.y - y;
            double dz = fx.z - z;
            if (dx * dx + dy * dy + dz * dz <= MERGE_DIST_SQR) {
                fx.birthMs = now;
                return true;
            }
        }
        return false;
    }

    // MC 的 yaw=0 朝 +Z、yaw=90 朝 -X，朝向是 (-sin yaw, cos yaw)；几何基元按 (cos a, sin a) 取点，代进去 a = yaw + 90°
    private static float toBaseAngle(float yawDegrees) {
        return (float) (Math.toRadians(yawDegrees) + Math.PI / 2.0);
    }

    private static long durationFor(int type) {
        switch (type) {
            case CombatArtEffectPacket.TYPE_IAI_SLASH:
                return 650L;
            case CombatArtEffectPacket.TYPE_SPIN_SLASH:
                // 和附魔里玩家旋转的 12 刻（600ms）大致同步
                return 750L;
            case CombatArtEffectPacket.TYPE_PRAYER_STRIKE:
                return 950L;
            case CombatArtEffectPacket.TYPE_WATERFOWL_FLURRY:
                return WATERFOWL_DURATION_MS;
            case CombatArtEffectPacket.TYPE_INDOMITABLE:
                return 600L;
            case CombatArtEffectPacket.TYPE_LION_CLAW:
                return 650L;
            case CombatArtEffectPacket.TYPE_DOUBLE_SLASH:
                return 680L;
            case CombatArtEffectPacket.TYPE_LUNGE_UP:
                // 附魔里目标 5 刻（250ms）后才被击飞，弧顶火花要压在那一刻
                return 750L;
            case CombatArtEffectPacket.TYPE_PARRY_WINDOW:
                return PARRY_WINDOW_DURATION_MS;
            case CombatArtEffectPacket.TYPE_SHIELD_BASH:
                return 550L;

            case CombatArtEffectPacket.TYPE_BLOOD_BLADE:
                return 700L;
            case CombatArtEffectPacket.TYPE_WAVE_STONE:
                return 580L;
            case CombatArtEffectPacket.TYPE_GOLDEN_LAW:
                return 650L;
            case CombatArtEffectPacket.TYPE_SKY_SHOT:
                return 800L;
            case CombatArtEffectPacket.TYPE_HARD_ARROW:
                return 600L;
            default:
                return 700L;
        }
    }

    public static float progressFor(@Nonnull CombatArtEffect fx, long now) {
        long elapsed = now - fx.birthMs;
        if (elapsed <= 0L) {
            return 0f;
        }
        float p = elapsed / (float) fx.durationMs;
        if (p < 0f) {
            return 0f;
        }
        return Math.min(p, 1f);
    }

    // 由 CombatArtEffectClientTicker 调：本类不能碰客户端专有的类，网络包类引用它时两端都要能加载
    static void tick(boolean inWorld) {
        if (!inWorld) {
            ACTIVE.clear();
            return;
        }
        if (ACTIVE.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        ACTIVE.removeIf(fx -> now - fx.birthMs >= fx.durationMs);
    }

    public static List<CombatArtEffect> getActive() {
        return ACTIVE;
    }

    public static void clear() {
        ACTIVE.clear();
    }
}
