package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.client.RenderLevelStageEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.joml.Matrix4f;
import pers.roinflam.carianstyle.network.AoeEffectPacket;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 细节系数按到演出视觉边界的距离取，不按到中心：演出本身就很大，站在花瓣边上离花心有 14 格，按中心算会把贴脸的花瓣削掉。
// 角度均布的元素（放射线、刻度、焰舌）按步长抽，不能截断，截断会只朝一侧喷；星形、多边形法阵不削，它们是辨认演出的依据。
// 闪电主干先按全段数算完节点再跳着连线：段数决定 rng 推进次数，直接少算的话走近走远电柱形状会跳。花瓣只削细分不削瓣数，减瓣数会重新均布、远近切换时花像重长一遍。
// 传给 drawPetal 的 deep / mid / tip 只能是 C_ 只读常量，不能传 SCRATCH 或花瓣缓冲，脊线循环里会反复读它们。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class AoeEffectRenderer {

    // 抬高一点，免得和地面 z-fighting
    private static final float Y_OFFSET = 0.02f;
    private static final double CULL = 96.0;
    private static final float TAU = (float) (Math.PI * 2.0);

    // 环半径能到 14 格以上（立体花爆发环），20 段偏离约 17cm；比实体渲染器的下限高，再低就看得出棱角
    private static final int RING_SEGMENTS_MIN = 20;

    // 降到 2 段花瓣会变成折角明显的三角片
    private static final int PETAL_SEGMENTS_MIN = 3;

    // 再低就近似直线，不像闪电了
    private static final int LIGHTNING_SEGMENTS_MIN = 6;

    private static final int LIGHTNING_BRANCH_SEGMENTS_MIN = 2;

    // 这层占主干顶点的三分之一，远处和中层辉光糊在一起
    private static final float LIGHTNING_HALO_KEEP_THRESHOLD = 0.55f;

    private static final float SPARK_KEEP_THRESHOLD = 0.45f;

    private static final float PETAL_INNER_LAYER_KEEP_THRESHOLD = 0.4f;

    // 分段只为沿高度做透明度渐变，1 段会变成不透明的方棱柱
    private static final int MOON_COLUMN_SEGMENTS_MIN = 3;

    // 月轮是这套演出的标志，下限比通用环高；半径约 1.7 格，18 段偏离约 2.6cm
    private static final int MOON_DISC_SEGMENTS_MIN = 18;

    private static final float MOON_DUST_KEEP_THRESHOLD = 0.45f;

    private static final float MOON_TICK_KEEP_THRESHOLD = 0.5f;

    private static final float SACRED_MOTE_KEEP_THRESHOLD = 0.45f;

    // 爆发冲击环是 radius × 1.9，最占视野的就是它
    private static final double SCARLET_BLOOM_VISUAL_SCALE = 1.9;

    // 爆发冲击环是 radius × 1.75
    private static final double FRENZIED_FLAME_VISUAL_SCALE = 1.75;

    // 视觉体量在 28 格高的电柱上，取柱高的 0.4 倍（约 11 格），贴着柱子仰头看时不被削
    private static final double LIGHTNING_VISUAL_RADIUS_FACTOR = 0.4;

    // 月轮悬在 3.4 格高处，主体在头顶，按这个高度换算后和名义半径取大值
    private static final double MOON_VISUAL_RADIUS_FACTOR = 0.9;

    private static final int CAUSALITY_GOLD = 0xFFD24A;
    private static final int CAUSALITY_VIOLET = 0xB47BFF;
    private static final int FROST_ICE = 0x9ED8FF;
    private static final int FROST_WHITE = 0xEAF6FF;
    private static final int REPULSE_WHITE = 0xF0F4FF;
    private static final int SCARLET = 0xE0244A;
    private static final int SCARLET_DEEP = 0x800018;
    private static final int SCARLET_HOT = 0xFFD0D8;
    private static final int FRENZY_YELLOW = 0xFFE020;
    private static final int FRENZY_ORANGE = 0xFF6A1A;
    private static final int FRENZY_WHITE = 0xFFF4C0;
    private static final int GENERIC_BLUE = 0xCFE0FF;

    // 原作龙雷的核心极亮发白
    private static final int LIGHTNING_CORE = 0xFFF0F0;
    private static final int LIGHTNING_GLOW = 0xFF2A36;
    private static final int LIGHTNING_DEEP = 0xC81022;

    // 和 DarkMoonRenderer 用同一组三色
    private static final int MOON_CORE = 0xF0F6FF;
    private static final int MOON_GLOW = 0xA8C4F0;
    private static final int MOON_DEEP = 0x3F5C99;

    private static final int SACRED_CORE = 0xFFFBE8;
    private static final int SACRED_GOLD = 0xFFD470;
    private static final int SACRED_DEEP = 0xC08A28;

    // C_ 开头的是类加载时解包好的常量数组，只读：Java 没有不可变数组，误当 VisualColor.*Into 的 dst 传进去会永久污染这个配色

    private static final float[] C_CAUSALITY_GOLD = VisualColor.constant(CAUSALITY_GOLD);
    private static final float[] C_CAUSALITY_VIOLET = VisualColor.constant(CAUSALITY_VIOLET);
    private static final float[] C_FROST_ICE = VisualColor.constant(FROST_ICE);
    private static final float[] C_FROST_WHITE = VisualColor.constant(FROST_WHITE);
    private static final float[] C_REPULSE_WHITE = VisualColor.constant(REPULSE_WHITE);
    private static final float[] C_SCARLET = VisualColor.constant(SCARLET);
    private static final float[] C_SCARLET_DEEP = VisualColor.constant(SCARLET_DEEP);
    private static final float[] C_SCARLET_HOT = VisualColor.constant(SCARLET_HOT);
    private static final float[] C_FRENZY_YELLOW = VisualColor.constant(FRENZY_YELLOW);
    private static final float[] C_FRENZY_ORANGE = VisualColor.constant(FRENZY_ORANGE);
    private static final float[] C_FRENZY_WHITE = VisualColor.constant(FRENZY_WHITE);
    private static final float[] C_GENERIC_BLUE = VisualColor.constant(GENERIC_BLUE);
    private static final float[] C_LIGHTNING_CORE = VisualColor.constant(LIGHTNING_CORE);
    private static final float[] C_LIGHTNING_GLOW = VisualColor.constant(LIGHTNING_GLOW);
    private static final float[] C_LIGHTNING_DEEP = VisualColor.constant(LIGHTNING_DEEP);
    private static final float[] C_MOON_CORE = VisualColor.constant(MOON_CORE);
    private static final float[] C_MOON_GLOW = VisualColor.constant(MOON_GLOW);
    private static final float[] C_MOON_DEEP = VisualColor.constant(MOON_DEEP);
    private static final float[] C_SACRED_CORE = VisualColor.constant(SACRED_CORE);
    private static final float[] C_SACRED_GOLD = VisualColor.constant(SACRED_GOLD);
    private static final float[] C_SACRED_DEEP = VisualColor.constant(SACRED_DEEP);

    // 和 PETAL_COL_B 配对：drawPetal 每段要同时拿根侧和尖侧两个颜色，共用一个缓冲整片花瓣会变成纯色。
    // 写完立即用，不能跨调用留着
    private static final float[] PETAL_COL_A = new float[VisualColor.RGB];

    private static final float[] PETAL_COL_B = new float[VisualColor.RGB];

    private static final int PETAL_SEGMENTS = 8;

    // drawPetal 不会嵌套调用自己，才能共用这个静态缓冲；只在渲染线程用
    private static final double[] PETAL_HOR = new double[PETAL_SEGMENTS + 1];

    private static final double[] PETAL_VER = new double[PETAL_SEGMENTS + 1];

    // 只给算完立刻画掉的一次性混色用，写完立即用。
    // 别传进 drawPetalLayer，花瓣循环跑到一半配色会被改掉
    private static final float[] SCRATCH = new float[VisualColor.RGB];

    private static final double LIGHTNING_HEIGHT = 28.0;
    private static final int LIGHTNING_SEGMENTS = 18;
    private static final double LIGHTNING_WANDER = 0.65;
    private static final double LIGHTNING_MAX_OFFSET = 3.0;
    private static final double LIGHTNING_CORE_HALF = 0.16;
    private static final double LIGHTNING_GLOW_HALF = 0.52;
    private static final double LIGHTNING_HALO_HALF = 1.05;
    private static final int LIGHTNING_BRANCHES = 6;
    private static final int LIGHTNING_BRANCH_SEGMENTS = 5;
    private static final double LIGHTNING_BRANCH_STEP = 1.7;

    // 约在玩家头顶上方 1.5 格
    private static final double MOON_DISC_HEIGHT = 3.4;
    private static final double MOON_DISC_RADIUS_FACTOR = 0.48;
    private static final int MOON_DISC_SEGMENTS = 32;
    private static final int MOON_TICK_COUNT = 16;
    private static final double MOON_COLUMN_HEIGHT = 3.4;
    private static final int MOON_COLUMN_SEGMENTS = 8;
    private static final double MOON_COLUMN_HALF = 0.62;
    private static final int MOON_RING_COUNT = 3;
    private static final int MOON_DUST_COUNT = 14;
    private static final double MOON_DUST_RISE = 3.0;
    private static final double MOON_DUST_LENGTH = 0.32;
    private static final double MOON_DUST_HALF = 0.035;


    private static final float MOON_APPEAR_SECONDS = 0.9f;
    private static final float MOON_FADE_SECONDS = 1.8f;
    private static final float MOON_FLASH_SECONDS = 0.5f;
    private static final float MOON_COLUMN_DROP_DELAY = 0.15f;
    private static final float MOON_COLUMN_DROP_SECONDS = 0.7f;
    private static final float MOON_COLUMN_FADE_START = 1.5f;
    private static final float MOON_COLUMN_FADE_END = 3.5f;
    // 不收到 0：柱子全没了会让人以为效果结束了；留三成看得出还在回血，又不会 20 秒一直挡视野
    private static final float MOON_COLUMN_MIN_STRENGTH = 0.3f;
    private static final float MOON_DISC_ROT_SPEED = 0.5f;
    // 1 圈/秒，对齐每秒回一次血
    private static final float MOON_RING_PER_SECOND = 1.0f;
    private static final float MOON_DUST_PER_SECOND = 0.4f;

    private static final int MOON_SPHERE_RINGS = 6;
    // 3 环还读得出明暗渐变，再低会出现色带
    private static final int MOON_SPHERE_RINGS_MIN = 3;
    // 满月所以光源接近正照，只留一点侧偏：太正球会退化成平盘
    private static final float MOON_LIGHT_U = -0.22f;
    private static final float MOON_LIGHT_V = 0.26f;
    private static final float MOON_LIGHT_W = 0.94f;
    // 0 会让暗侧纯黑，像挖了个洞
    private static final float MOON_AMBIENT = 0.42f;

    private static final float MARIA_ALPHA = 0.30f;


    // 纯亮圆盘读起来像光球，叠上几块暗斑才像月亮。坐标手调，刻意大小不一、分布不对称
    private static final float[] MOON_MARIA = {
            -0.25f, 0.30f, 0.30f,
            0.28f, 0.12f, 0.22f,
            -0.05f, -0.28f, 0.26f,
            0.35f, -0.35f, 0.16f,
            -0.42f, -0.08f, 0.14f
    };

    // 约在人形躯干处
    private static final double SACRED_CROSS_HEIGHT = 1.05;
    private static final double SACRED_CROSS_LENGTH_FACTOR = 0.95;
    private static final double SACRED_CROSS_HALF = 0.075;
    private static final int SACRED_MOTE_COUNT = 10;
    private static final double SACRED_MOTE_RISE = 2.4;
    private static final double SACRED_MOTE_LENGTH = 0.28;
    private static final double SACRED_MOTE_HALF = 0.03;

    // LOD 只改绘制时的连线步长，节点总按全段数生成，所以定长刚好。
    // drawRedLightning 不会嵌套调用自己，Y、Z 两个缓冲同理
    private static final double[] LIGHTNING_NX = new double[LIGHTNING_SEGMENTS + 1];

    private static final double[] LIGHTNING_NY = new double[LIGHTNING_SEGMENTS + 1];

    private static final double[] LIGHTNING_NZ = new double[LIGHTNING_SEGMENTS + 1];

    private AoeEffectRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 放在任何实体查询和几何计算之前，放进循环里就只省掉了绘制
        if (!VisualToggle.isEnabled(VisualEffectType.AOE)) {
            return;
        }
        List<AoeEffectManager.AoeEffect> list = AoeEffectManager.getActive();
        if (list.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        BufferBuilder builder = VisualBatch.builder();
        if (builder == null) {
            return;
        }
        Vec3 cam = VisualBatch.cameraPosition();
        if (cam == null) {
            return;
        }

        long now = System.currentTimeMillis();
        double cullSqr = CULL * CULL;

        boolean anyVisible = false;
        for (AoeEffectManager.AoeEffect fx : list) {
            double dx = fx.x - cam.x;
            double dy = fx.y - cam.y;
            double dz = fx.z - cam.z;
            if (dx * dx + dy * dy + dz * dz > cullSqr) {
                continue;
            }
            float progress = (now - fx.birthMs) / (float) fx.durationMs;
            if (progress > 0.0005f && progress < 1f) {
                anyVisible = true;
                break;
            }
        }

        if (!anyVisible) {
            return;
        }

        Matrix4f matrix = VisualBatch.matrix();
        float partial = VisualBatch.partialTick();

        for (AoeEffectManager.AoeEffect fx : list) {
            double fxX = fx.x;
            double fxY = fx.y;
            double fxZ = fx.z;
            if (fx.entityId >= 0) {
                Entity bound = mc.level.getEntity(fx.entityId);
                if (bound != null && bound.isAlive()) {
                    Vec3 pos = bound.getPosition(partial);
                    fxX = pos.x;
                    fxY = pos.y;
                    fxZ = pos.z;
                    fx.x = fxX;
                    fx.y = fxY;
                    fx.z = fxZ;
                }
            }
            double dx = fxX - cam.x;
            double dy = fxY - cam.y;
            double dz = fxZ - cam.z;
            double distSqr = dx * dx + dy * dy + dz * dz;
            if (distSqr > cullSqr) {
                continue;
            }
            float progress = AoeEffectManager.progressFor(fx, now);
            double rx = fxX - cam.x;
            double ry = fxY - cam.y + Y_OFFSET;
            double rz = fxZ - cam.z;

            float detail = detailFor(fx.type, distSqr, fx.radius);
            // 这里不登记的话全局 crowdFactor 会被低估，别的接了 LOD 的渲染器在团战时削得不够
            VisualLod.countInstance();

            // 满月用总秒数把 progress 换算回绝对秒数，10 秒版和 20 秒版动画速度一样
            float totalSeconds = fx.durationMs / 1000f;
            dispatch(builder, matrix, fx.type, rx, ry, rz, fx.radius, progress, fx.seed, totalSeconds, detail);
        }
    }

    private static float detailFor(int type, double distSqr, double radius) {
        double visualRadius = visualRadiusFor(type, radius);
        double edge = Math.max(0.0, Math.sqrt(distSqr) - visualRadius);
        return VisualLod.detail(edge * edge);
    }

    private static double visualRadiusFor(int type, double radius) {
        switch (type) {
            case AoeEffectPacket.TYPE_SCARLET_BLOOM:
                return radius * SCARLET_BLOOM_VISUAL_SCALE;
            case AoeEffectPacket.TYPE_FRENZIED_FLAME:
                return radius * FRENZIED_FLAME_VISUAL_SCALE;
            case AoeEffectPacket.TYPE_RED_LIGHTNING:
                return Math.max(radius, LIGHTNING_HEIGHT * LIGHTNING_VISUAL_RADIUS_FACTOR);
            case AoeEffectPacket.TYPE_MOON_BLESSING:
                return Math.max(radius, MOON_DISC_HEIGHT * MOON_VISUAL_RADIUS_FACTOR);
            default:
                return radius;
        }
    }

    private static void dispatch(BufferBuilder b, Matrix4f m, int type,
                                 double cx, double cy, double cz, double radius, float p,
                                 long seed, float totalSeconds, float detail) {
        switch (type) {
            case AoeEffectPacket.TYPE_CAUSALITY -> drawCausality(b, m, cx, cy, cz, radius, p, detail);
            case AoeEffectPacket.TYPE_FROST_QUAKE -> drawFrostQuake(b, m, cx, cy, cz, radius, p, detail);
            case AoeEffectPacket.TYPE_REPULSION -> drawRepulsion(b, m, cx, cy, cz, radius, p, detail);
            case AoeEffectPacket.TYPE_SCARLET_BLOOM -> drawScarletBloom(b, m, cx, cy, cz, radius, p, detail);
            case AoeEffectPacket.TYPE_FRENZIED_FLAME -> drawFrenziedFlame(b, m, cx, cy, cz, radius, p, detail);
            case AoeEffectPacket.TYPE_RED_LIGHTNING -> drawRedLightning(b, m, cx, cy, cz, radius, p, seed, detail);
            case AoeEffectPacket.TYPE_MOON_BLESSING -> drawMoonBlessing(b, m, cx, cy, cz, radius, p, totalSeconds, detail);
            case AoeEffectPacket.TYPE_SACRED_PURGE -> drawSacredPurge(b, m, cx, cy, cz, radius, p, detail);
            default -> drawGeneric(b, m, cx, cy, cz, radius, p, detail);
        }
    }

    private static void drawCausality(BufferBuilder b, Matrix4f m,
                                      double cx, double cy, double cz, double radius, float p, float detail) {
        float fade = fadeInOut(p, 0.15f, 0.80f);
        if (fade <= 0f) {
            return;
        }
        float rot = p * 1.2f * TAU;
        double expand = easeOutCubic(clamp01(p / 0.30f));
        double rOuter = radius * (0.85 + 0.15 * expand);
        final float[] gold = C_CAUSALITY_GOLD;
        final float[] violet = C_CAUSALITY_VIOLET;
        double hw = lineHalf(radius);
        int segs = segmentsFor(rOuter, detail);

        glowRing(b, m, cx, cz, cy, rOuter, segs, gold, 0.85f * fade, 0.32f * fade, 0.07, 0.50);
        starPolygon(b, m, cx, cz, cy, radius * 0.62, 6, 2, rot, hw, gold, 0.70f * fade);
        polygonRing(b, m, cx, cz, cy, radius * 0.40, 6, rot, hw, gold, 0.55f * fade);
        float lash = clamp01((p - 0.30f) / 0.20f);
        if (lash > 0f) {
            double rl = radius * 0.20 + (radius - radius * 0.20) * easeOutCubic(lash);
            rays(b, m, cx, cz, cy, radius * 0.20, rl, 8, rot * 0.5f, hw,
                    violet, 0.75f * fade * lash, 0.05f * fade * lash, detail);
        }
        if (VisualLod.keepLayer(detail, SPARK_KEEP_THRESHOLD)) {
            for (int i = 0; i < 6; i++) {
                double ang = rot + TAU * i / 6.0;
                double px = cx + radius * 0.62 * Math.cos(ang);
                double pz = cz + radius * 0.62 * Math.sin(ang);
                float tw = 0.5f + 0.5f * (float) Math.sin(p * 18.0 + i);
                spark(b, m, px, pz, cy, (float) (radius * 0.035 + 0.07), gold, 0.8f * fade * tw);
            }
        }
    }

    private static void drawFrostQuake(BufferBuilder b, Matrix4f m,
                                       double cx, double cy, double cz, double radius, float p, float detail) {
        float fade = fadeInOut(p, 0.12f, 0.70f);
        if (fade <= 0f) {
            return;
        }
        final float[] ice = C_FROST_ICE;
        final float[] white = C_FROST_WHITE;
        double hw = lineHalf(radius);

        double grow = easeOutCubic(clamp01(p / 0.45f));
        double crackLen = radius * grow;
        // 两组地裂共用同一 detail → 抽取到相同的角度子集，内芯与外壳始终重合
        rays(b, m, cx, cz, cy, radius * 0.10, crackLen, 12, 0f, hw, ice,
                0.80f * fade, 0.08f * fade, detail);
        rays(b, m, cx, cz, cy, radius * 0.10, crackLen * 0.70, 12, 0f, hw * 0.7,
                white, 0.90f * fade, 0.10f * fade, detail);

        for (int i = 0; i < 2; i++) {
            float rp = clamp01((p - i * 0.12f) / 0.60f);
            if (rp <= 0f || rp >= 1f) {
                continue;
            }
            double rr = radius * easeOutCubic(rp);
            float a = (1f - rp) * fade;
            glowRing(b, m, cx, cz, cy, rr, segmentsFor(rr, detail), ice, 0.50f * a, 0.20f * a, 0.05, 0.35);
        }

        float rot = p * 0.6f * TAU;
        starPolygon(b, m, cx, cz, cy, radius * 0.18, 8, 3, rot, hw, white, 0.70f * fade);
        polygonRing(b, m, cx, cz, cy, radius * 0.12, 6, -rot, hw, ice, 0.60f * fade);

        if (p < 0.20f) {
            spark(b, m, cx, cz, cy, (float) (radius * 0.10 + 0.20), white, (0.20f - p) / 0.20f * fade);
        }
    }

    private static void drawRepulsion(BufferBuilder b, Matrix4f m,
                                      double cx, double cy, double cz, double radius, float p, float detail) {
        float fade = 1f - smoothstep(0.40f, 1f, p);
        if (fade <= 0f) {
            return;
        }
        final float[] w = C_REPULSE_WHITE;
        double expand = easeOutCubic(clamp01(p / 0.70f));
        double r1 = radius * expand;
        double r2 = radius * 0.6 * expand;
        glowRing(b, m, cx, cz, cy, r1, segmentsFor(r1, detail), w, 0.85f * fade, 0.35f * fade, 0.06, 0.45);
        glowRing(b, m, cx, cz, cy, r2, segmentsFor(r2, detail), w, 0.50f * fade, 0.20f * fade, 0.05, 0.30);
    }

    // 时长由服务端按实际回血时间发下来（不带暗月 10 秒、带暗月 20 秒）；动画速度都按每秒算，两版转速、节奏一样，只是持续段长短不同。
    // 回春环向内收拢：其余环形演出全是向外扩散，反过来读作能量往身上汇聚，同屏叠加也分得开。
    // 月尘、月海、刻度按步长抽取；球体细节再低也完整画，它是这套演出的标志。
    private static void drawMoonBlessing(BufferBuilder b, Matrix4f m,
                                         double cx, double cy, double cz, double radius,
                                         float p, float totalSeconds, float detail) {
        float age = p * totalSeconds;

        float fade = 1f - smoothstep(totalSeconds - MOON_FADE_SECONDS, totalSeconds, age);
        if (fade <= 0f) {
            return;
        }

        final float[] core = C_MOON_CORE;
        final float[] glow = C_MOON_GLOW;
        final float[] deep = C_MOON_DEEP;

        float appear = (float) easeOutCubic(clamp01(age / MOON_APPEAR_SECONDS));
        float breath = 0.94f + 0.06f * Mth.sin(age * 1.8f);

        double discY = cy + MOON_DISC_HEIGHT;
        double discRadius = radius * MOON_DISC_RADIUS_FACTOR * appear * breath;
        float rot = age * MOON_DISC_ROT_SPEED;

        float rgX = VisualBatch.rightX();
        float rgY = VisualBatch.rightY();
        float rgZ = VisualBatch.rightZ();
        float upX = VisualBatch.upX();
        float upY = VisualBatch.upY();
        float upZ = VisualBatch.upZ();

        int discSegs = VisualLod.scaleSegments(MOON_DISC_SEGMENTS, MOON_DISC_SEGMENTS_MIN, detail);
        int discRings = VisualLod.scaleSegments(MOON_SPHERE_RINGS, MOON_SPHERE_RINGS_MIN, detail);

        band(b, m, cx, cz, cy, 0.0, radius * 1.05, segmentsFor(radius, detail),
                deep[0], deep[1], deep[2], 0.05f * fade * appear, 0.13f * fade * appear);

        float drop = (float) easeOutCubic(clamp01((age - MOON_COLUMN_DROP_DELAY) / MOON_COLUMN_DROP_SECONDS));
        float columnStrength = 1f - (1f - MOON_COLUMN_MIN_STRENGTH)
                * smoothstep(MOON_COLUMN_FADE_START, MOON_COLUMN_FADE_END, age);
        double columnBottom = discY - MOON_COLUMN_HEIGHT * drop;
        if (discY > columnBottom + 1.0e-4 && columnStrength > 0.02f) {
            int columnSegs = VisualLod.scaleSegments(
                    MOON_COLUMN_SEGMENTS, MOON_COLUMN_SEGMENTS_MIN, detail);
            double segLen = (discY - columnBottom) / columnSegs;
            // 柱身半宽也随强度收细——只调 alpha 的话远看仍是一根粗柱子
            double halfMul = 0.35 + 0.65 * columnStrength;
            for (int i = 0; i < columnSegs; i++) {
                double y0 = columnBottom + segLen * i;
                double y1 = y0 + segLen;
                float u0 = (float) i / columnSegs;
                float u1 = (float) (i + 1) / columnSegs;
                float a0 = (0.35f + 0.65f * u0) * fade * columnStrength;
                float a1 = (0.35f + 0.65f * u1) * fade * columnStrength;
                lightningSegment(b, m, cx, y0, cz, cx, y1, cz,
                        MOON_COLUMN_HALF * 1.9 * halfMul, deep, 0.16f * a0, 0.16f * a1);
                lightningSegment(b, m, cx, y0, cz, cx, y1, cz,
                        MOON_COLUMN_HALF * halfMul, glow, 0.42f * a0, 0.42f * a1);
                lightningSegment(b, m, cx, y0, cz, cx, y1, cz,
                        MOON_COLUMN_HALF * 0.3 * halfMul, core, 0.85f * a0, 0.85f * a1);
            }
        }

        if (discRadius > 0.05) {
            float discAlpha = fade * appear;

            bbSphere(b, m, cx, discY, cz, discRadius, discRings, discSegs,
                    rgX, rgY, rgZ, upX, upY, upZ, core,
                    MOON_LIGHT_U, MOON_LIGHT_V, MOON_LIGHT_W,
                    MOON_AMBIENT, 0.92f * discAlpha);

            int mariaCount = MOON_MARIA.length / 3;
            int mariaDrawn = VisualLod.scale(mariaCount, detail);
            int mariaStep = Math.max(1, mariaCount / mariaDrawn);
            int mariaSegs = Math.max(6, discSegs / 3);
            for (int i = 0; i < mariaCount; i += mariaStep) {
                float mu = MOON_MARIA[i * 3];
                float mv = MOON_MARIA[i * 3 + 1];
                float mr = MOON_MARIA[i * 3 + 2];
                float shade = sphereShade(mu, mv, MOON_LIGHT_U, MOON_LIGHT_V, MOON_LIGHT_W, MOON_AMBIENT);
                float edge = Mth.sqrt(Math.max(0f, 1f - mu * mu - mv * mv));
                float mx = (float) (cx + rgX * (mu * discRadius) + upX * (mv * discRadius));
                float my = (float) (discY + rgY * (mu * discRadius) + upY * (mv * discRadius));
                float mz = (float) (cz + rgZ * (mu * discRadius) + upZ * (mv * discRadius));
                bbDisc(b, m, mx, my, mz, mr * discRadius * (0.55 + 0.45 * edge), mariaSegs,
                        rgX, rgY, rgZ, upX, upY, upZ,
                        deep, MARIA_ALPHA * shade * discAlpha, 0f);
            }

            // 柔光，不画硬轮廓线，硬边会破坏球感
            bbRing(b, m, cx, discY, cz, discRadius, discRadius * 1.22, discSegs, 0f,
                    rgX, rgY, rgZ, upX, upY, upZ, glow, 0.34f * discAlpha, 0f);

            // 按步长抽，截断的话刻度只剩一段圆弧
            if (VisualLod.keepLayer(detail, MOON_TICK_KEEP_THRESHOLD)) {
                int drawn = VisualLod.scale(MOON_TICK_COUNT, detail);
                int step = Math.max(1, MOON_TICK_COUNT / drawn);
                double rStart = discRadius * 1.26;
                double rEnd = rStart + discRadius * 0.20;
                double tickHalf = discRadius * 0.03;
                for (int i = 0; i < MOON_TICK_COUNT; i += step) {
                    // 角度基准用原始 MOON_TICK_COUNT，保证保留刻度的方位与全细节时一致
                    float a = rot + TAU * i / MOON_TICK_COUNT;
                    float ca = Mth.cos(a);
                    float sa = Mth.sin(a);
                    bbLine(b, m, cx, discY, cz, rgX, rgY, rgZ, upX, upY, upZ,
                            rStart * ca, rStart * sa, rEnd * ca, rEnd * sa,
                            tickHalf, glow, 0.5f * discAlpha, 0f);
                }
            }
        }

        int ringCount = VisualLod.scale(MOON_RING_COUNT, detail);
        for (int i = 0; i < ringCount; i++) {
            float phase = (float) i / ringCount;
            float t = frac(age * MOON_RING_PER_SECOND + phase);
            double rr = radius * (1.0 - easeOutCubic(t));
            if (rr <= 0.25) {
                continue;
            }
            float a = 0.55f * fade * smoothstep(0f, 0.12f, t) * (1f - smoothstep(0.82f, 1f, t));
            if (a <= 0.01f) {
                continue;
            }
            glowRing(b, m, cx, cz, cy, rr, segmentsFor(rr, detail), glow,
                    a, a * 0.4f, 0.05, 0.30);
        }

        if (VisualLod.keepLayer(detail, MOON_DUST_KEEP_THRESHOLD)) {
            int drawn = VisualLod.scale(MOON_DUST_COUNT, detail);
            int step = Math.max(1, MOON_DUST_COUNT / drawn);
            for (int i = 0; i < MOON_DUST_COUNT; i += step) {
                // 角度基准用原始 MOON_DUST_COUNT，保证保留光丝的方位与全细节时一致
                double ang = TAU * i / MOON_DUST_COUNT + age * 0.12;
                // 黄金比小数铺半径，使各条光丝的落点错开而不聚成一圈
                double fr = (i * 0.6180339) - Math.floor(i * 0.6180339);
                double rr = radius * (0.25 + 0.6 * fr);
                double px = cx + rr * Math.cos(ang);
                double pz = cz + rr * Math.sin(ang);

                float t = frac(age * MOON_DUST_PER_SECOND + i * 0.137f);
                double y0 = cy + t * MOON_DUST_RISE;
                double y1 = y0 + MOON_DUST_LENGTH;
                float a = 0.75f * fade * smoothstep(0f, 0.12f, t) * (1f - smoothstep(0.65f, 1f, t));
                if (a <= 0.01f) {
                    continue;
                }
                float[] col = (t < 0.5f) ? glow : core;
                lightningSegment(b, m, px, y0, pz, px, y1, pz, MOON_DUST_HALF, col, a, 0f);
            }
        }

        if (age < MOON_FLASH_SECONDS) {
            float flash = 1f - age / MOON_FLASH_SECONDS;
            spark(b, m, cx, cz, cy, (float) (radius * 0.35 + 0.3), core, 0.85f * flash);
            glowRing(b, m, cx, cz, cy, radius * 0.6, segmentsFor(radius, detail), core,
                    0.6f * flash, 0.3f * flash, 0.10, 0.45);
        }
    }

    // POSITION_COLOR 没有光照，逐顶点按球面法线 (u, v, sqrt(1 - u² - v²)) 做兰伯特着色才有球感。
    // 月相就是光源方向，L = (0,0,1) 为满月，越偏越接近新月
    private static void bbSphere(BufferBuilder b, Matrix4f m,
                                 double cx, double cy, double cz, double radius,
                                 int rings, int segments,
                                 float rgX, float rgY, float rgZ, float upX, float upY, float upZ,
                                 float[] col, float lu, float lv, float lw,
                                 float ambient, float alpha) {
        if (alpha <= 0.004f || radius <= 1.0e-4 || rings < 1 || segments < 3) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float cxf = (float) cx, cyf = (float) cy, czf = (float) cz;
        float rad = (float) radius;

        for (int i = 0; i < rings; i++) {
            float t0 = (float) i / rings;
            float t1 = (float) (i + 1) / rings;
            for (int j = 0; j < segments; j++) {
                float a0 = TAU * j / segments;
                float a1 = TAU * (j + 1) / segments;
                float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

                float u00 = t0 * c0, v00 = t0 * s0;
                float u01 = t0 * c1, v01 = t0 * s1;
                float u11 = t1 * c1, v11 = t1 * s1;
                float u10 = t1 * c0, v10 = t1 * s0;

                float sh00 = sphereShade(u00, v00, lu, lv, lw, ambient);
                float sh01 = sphereShade(u01, v01, lu, lv, lw, ambient);
                float sh11 = sphereShade(u11, v11, lu, lv, lw, ambient);
                float sh10 = sphereShade(u10, v10, lu, lv, lw, ambient);

                float x00 = cxf + rgX * (u00 * rad) + upX * (v00 * rad);
                float y00 = cyf + rgY * (u00 * rad) + upY * (v00 * rad);
                float z00 = czf + rgZ * (u00 * rad) + upZ * (v00 * rad);
                float x01 = cxf + rgX * (u01 * rad) + upX * (v01 * rad);
                float y01 = cyf + rgY * (u01 * rad) + upY * (v01 * rad);
                float z01 = czf + rgZ * (u01 * rad) + upZ * (v01 * rad);
                float x11 = cxf + rgX * (u11 * rad) + upX * (v11 * rad);
                float y11 = cyf + rgY * (u11 * rad) + upY * (v11 * rad);
                float z11 = czf + rgZ * (u11 * rad) + upZ * (v11 * rad);
                float x10 = cxf + rgX * (u10 * rad) + upX * (v10 * rad);
                float y10 = cyf + rgY * (u10 * rad) + upY * (v10 * rad);
                float z10 = czf + rgZ * (u10 * rad) + upZ * (v10 * rad);

                float aIn = alpha;
                float aOut = (i == rings - 1) ? alpha * 0.82f : alpha;

                b.vertex(m, x00, y00, z00).color(r * sh00, g * sh00, bl * sh00, aIn).endVertex();
                b.vertex(m, x01, y01, z01).color(r * sh01, g * sh01, bl * sh01, aIn).endVertex();
                b.vertex(m, x11, y11, z11).color(r * sh11, g * sh11, bl * sh11, aOut).endVertex();

                b.vertex(m, x00, y00, z00).color(r * sh00, g * sh00, bl * sh00, aIn).endVertex();
                b.vertex(m, x11, y11, z11).color(r * sh11, g * sh11, bl * sh11, aOut).endVertex();
                b.vertex(m, x10, y10, z10).color(r * sh10, g * sh10, bl * sh10, aOut).endVertex();
            }
        }
    }

    private static float sphereShade(float u, float v, float lu, float lv, float lw, float ambient) {
        float nzSq = 1f - u * u - v * v;
        float nz = (nzSq <= 0f) ? 0f : Mth.sqrt(nzSq);
        float lam = u * lu + v * lv + nz * lw;
        if (lam < 0f) {
            lam = 0f;
        }
        return ambient + (1f - ambient) * lam;
    }

    // band / line / spark 都在水平面上，画月轮平视只剩一条线；下面这几个用相机的 right / up 张平面

    private static void bbDisc(BufferBuilder b, Matrix4f m,
                               double cx, double cy, double cz, double radius, int segments,
                               float rgX, float rgY, float rgZ, float upX, float upY, float upZ,
                               float[] col, float centerAlpha, float edgeAlpha) {
        if (centerAlpha <= 0.004f && edgeAlpha <= 0.004f) {
            return;
        }
        if (radius <= 1.0e-4) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float cxf = (float) cx, cyf = (float) cy, czf = (float) cz;
        float pex = 0f, pey = 0f, pez = 0f;
        for (int i = 0; i <= segments; i++) {
            float ang = TAU * i / segments;
            float ca = Mth.cos(ang) * (float) radius;
            float sa = Mth.sin(ang) * (float) radius;
            float ex = cxf + rgX * ca + upX * sa;
            float ey = cyf + rgY * ca + upY * sa;
            float ez = czf + rgZ * ca + upZ * sa;
            if (i > 0) {
                b.vertex(m, cxf, cyf, czf).color(r, g, bl, centerAlpha).endVertex();
                b.vertex(m, pex, pey, pez).color(r, g, bl, edgeAlpha).endVertex();
                b.vertex(m, ex, ey, ez).color(r, g, bl, edgeAlpha).endVertex();
            }
            pex = ex;
            pey = ey;
            pez = ez;
        }
    }

    private static void bbRing(BufferBuilder b, Matrix4f m,
                               double cx, double cy, double cz,
                               double rInner, double rOuter, int segments, float rot,
                               float rgX, float rgY, float rgZ, float upX, float upY, float upZ,
                               float[] col, float alphaInner, float alphaOuter) {
        if (rOuter <= rInner || segments < 3) {
            return;
        }
        if (alphaInner <= 0.004f && alphaOuter <= 0.004f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float cxf = (float) cx, cyf = (float) cy, czf = (float) cz;
        float ri = (float) rInner, ro = (float) rOuter;
        float prevCos = Mth.cos(rot);
        float prevSin = Mth.sin(rot);
        for (int i = 1; i <= segments; i++) {
            float a = rot + TAU * i / segments;
            float ca = Mth.cos(a);
            float sa = Mth.sin(a);

            float ox0 = cxf + (rgX * prevCos + upX * prevSin) * ro;
            float oy0 = cyf + (rgY * prevCos + upY * prevSin) * ro;
            float oz0 = czf + (rgZ * prevCos + upZ * prevSin) * ro;
            float ox1 = cxf + (rgX * ca + upX * sa) * ro;
            float oy1 = cyf + (rgY * ca + upY * sa) * ro;
            float oz1 = czf + (rgZ * ca + upZ * sa) * ro;
            float ix0 = cxf + (rgX * prevCos + upX * prevSin) * ri;
            float iy0 = cyf + (rgY * prevCos + upY * prevSin) * ri;
            float iz0 = czf + (rgZ * prevCos + upZ * prevSin) * ri;
            float ix1 = cxf + (rgX * ca + upX * sa) * ri;
            float iy1 = cyf + (rgY * ca + upY * sa) * ri;
            float iz1 = czf + (rgZ * ca + upZ * sa) * ri;

            b.vertex(m, ox0, oy0, oz0).color(r, g, bl, alphaOuter).endVertex();
            b.vertex(m, ox1, oy1, oz1).color(r, g, bl, alphaOuter).endVertex();
            b.vertex(m, ix1, iy1, iz1).color(r, g, bl, alphaInner).endVertex();

            b.vertex(m, ox0, oy0, oz0).color(r, g, bl, alphaOuter).endVertex();
            b.vertex(m, ix1, iy1, iz1).color(r, g, bl, alphaInner).endVertex();
            b.vertex(m, ix0, iy0, iz0).color(r, g, bl, alphaInner).endVertex();

            // 漏了这两行整环会塌成一个扇形
            prevCos = ca;
            prevSin = sa;
        }
    }

    private static void bbLine(BufferBuilder b, Matrix4f m,
                               double cx, double cy, double cz,
                               float rgX, float rgY, float rgZ, float upX, float upY, float upZ,
                               double px1, double py1, double px2, double py2,
                               double hw, float[] col, float a1, float a2) {
        if (a1 <= 0.004f && a2 <= 0.004f) {
            return;
        }
        double ddx = px2 - px1;
        double ddy = py2 - py1;
        double len = Math.sqrt(ddx * ddx + ddy * ddy);
        if (len < 1.0e-6) {
            return;
        }
        double nx = -ddy / len * hw;
        double ny = ddx / len * hw;

        float r = col[0], g = col[1], bl = col[2];
        float cxf = (float) cx, cyf = (float) cy, czf = (float) cz;

        float a1u = (float) (px1 + nx), a1w = (float) (py1 + ny);
        float a2u = (float) (px1 - nx), a2w = (float) (py1 - ny);
        float b1u = (float) (px2 + nx), b1w = (float) (py2 + ny);
        float b2u = (float) (px2 - nx), b2w = (float) (py2 - ny);

        float ax1 = cxf + rgX * a1u + upX * a1w;
        float ay1 = cyf + rgY * a1u + upY * a1w;
        float az1 = czf + rgZ * a1u + upZ * a1w;
        float ax2 = cxf + rgX * a2u + upX * a2w;
        float ay2 = cyf + rgY * a2u + upY * a2w;
        float az2 = czf + rgZ * a2u + upZ * a2w;
        float bx1 = cxf + rgX * b1u + upX * b1w;
        float by1 = cyf + rgY * b1u + upY * b1w;
        float bz1 = czf + rgZ * b1u + upZ * b1w;
        float bx2 = cxf + rgX * b2u + upX * b2w;
        float by2 = cyf + rgY * b2u + upY * b2w;
        float bz2 = czf + rgZ * b2u + upZ * b2w;

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx1, by1, bz1).color(r, g, bl, a2).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();
        b.vertex(m, ax2, ay2, az2).color(r, g, bl, a1).endVertex();
    }

    // 地面演出已经够密，再加一个平面法阵分不清，所以做成悬在躯干高度的三维十字。
    // 十字光刃不削：只有 3 条线、约 50 顶点，少一条就不是十字
    private static void drawSacredPurge(BufferBuilder b, Matrix4f m,
                                        double cx, double cy, double cz, double radius, float p, float detail) {
        float fade = 1f - smoothstep(0.45f, 1f, p);
        if (fade <= 0f) {
            return;
        }

        final float[] core = C_SACRED_CORE;
        final float[] gold = C_SACRED_GOLD;
        final float[] deep = C_SACRED_DEEP;

        double bodyY = cy + SACRED_CROSS_HEIGHT;

        float open = (float) easeOutCubic(clamp01(p / 0.25f));
        double armLen = radius * SACRED_CROSS_LENGTH_FACTOR * open;
        if (armLen > 0.05) {
            float crossAlpha = 0.95f * fade;
            lightningSegment(b, m, cx, bodyY - armLen, cz, cx, bodyY + armLen, cz,
                    SACRED_CROSS_HALF * 2.4, gold, 0.30f * crossAlpha, 0.05f * crossAlpha);
            lightningSegment(b, m, cx, bodyY - armLen, cz, cx, bodyY + armLen, cz,
                    SACRED_CROSS_HALF, core, crossAlpha, 0.15f * crossAlpha);
            line(b, m, cx - armLen, cz, cx + armLen, cz, bodyY, SACRED_CROSS_HALF * 2.4,
                    gold[0], gold[1], gold[2], 0.05f * crossAlpha, 0.05f * crossAlpha);
            line(b, m, cx - armLen, cz, cx + armLen, cz, bodyY, SACRED_CROSS_HALF,
                    core[0], core[1], core[2], crossAlpha, 0.15f * crossAlpha);
            line(b, m, cx, cz - armLen, cx, cz + armLen, bodyY, SACRED_CROSS_HALF,
                    core[0], core[1], core[2], crossAlpha, 0.15f * crossAlpha);
        }

        if (p < 0.2f) {
            float flash = 1f - p / 0.2f;
            spark(b, m, cx, cz, bodyY, (float) (radius * 0.4 + 0.25), core, 0.95f * flash);
        }

        float ringP = clamp01((p - 0.05f) / 0.6f);
        if (ringP > 0f && ringP < 1f) {
            double rr = radius * easeOutCubic(ringP);
            float ringFade = 1f - ringP;
            glowRing(b, m, cx, cz, cy, rr, segmentsFor(rr, detail), gold,
                    0.85f * ringFade * fade, 0.36f * ringFade * fade, 0.07, 0.42);
            float ring2 = clamp01((p - 0.18f) / 0.5f);
            if (ring2 > 0f && ring2 < 1f) {
                double rr2 = radius * 0.72 * easeOutCubic(ring2);
                glowRing(b, m, cx, cz, cy, rr2, segmentsFor(rr2, detail), deep,
                        0.5f * (1f - ring2) * fade, 0.22f * (1f - ring2) * fade, 0.05, 0.32);
            }
        }

        float emblem = smoothstep(0.03f, 0.15f, p) * (1f - smoothstep(0.5f, 0.75f, p));
        if (emblem > 0f) {
            float pulse = 0.65f + 0.35f * (float) Math.sin(p * 26.0);
            double len = radius * 0.75;
            double hw = Math.max(0.05, radius * 0.03);
            float a = 0.7f * emblem * pulse * fade;
            line(b, m, cx - len, cz, cx + len, cz, cy, hw, core[0], core[1], core[2], a, a);
            line(b, m, cx, cz - len, cx, cz + len, cy, hw, core[0], core[1], core[2], a, a);
            band(b, m, cx, cz, cy, 0.0, radius * 0.85, segmentsFor(radius, detail),
                    gold[0], gold[1], gold[2], 0.12f * emblem * fade, 0f);
        }

        if (VisualLod.keepLayer(detail, SACRED_MOTE_KEEP_THRESHOLD)) {
            float moteP = clamp01((p - 0.1f) / 0.9f);
            if (moteP > 0f) {
                int drawn = VisualLod.scale(SACRED_MOTE_COUNT, detail);
                int step = Math.max(1, SACRED_MOTE_COUNT / drawn);
                for (int i = 0; i < SACRED_MOTE_COUNT; i += step) {
                    // 角度基准用原始 SACRED_MOTE_COUNT，保证保留光尘方位与全细节时一致
                    double ang = TAU * i / SACRED_MOTE_COUNT;
                    double fr = (i * 0.6180339) - Math.floor(i * 0.6180339);
                    double rr = radius * (0.2 + 0.5 * fr);
                    double px = cx + rr * Math.cos(ang);
                    double pz = cz + rr * Math.sin(ang);

                    // 逐条错开起飞时刻，避免整圈光尘齐刷刷同时升起
                    float t = clamp01((moteP - i * 0.04f) / 0.75f);
                    if (t <= 0f) {
                        continue;
                    }
                    double y0 = cy + t * SACRED_MOTE_RISE;
                    double y1 = y0 + SACRED_MOTE_LENGTH;
                    float a = 0.8f * (1f - t) * fade;
                    if (a <= 0.01f) {
                        continue;
                    }
                    lightningSegment(b, m, px, y0, pz, px, y1, pz, SACRED_MOTE_HALF, gold, a, 0f);
                }
            }
        }
    }

    private static void drawScarletBloom(BufferBuilder b, Matrix4f m,
                                         double cx, double cy, double cz, double radius, float p, float detail) {
        final float[] red = C_SCARLET;
        final float[] deep = C_SCARLET_DEEP;
        final float[] hot = C_SCARLET_HOT;
        double hw = lineHalf(radius);
        float appear = clamp01(p / 0.015f);
        float rot = p * 0.35f * TAU;

        float open;
        if (p < 0.40f) {
            open = lerp(0.08f, 0.72f, (float) easeOutCubic(p / 0.40f));
        } else if (p < 0.44f) {
            open = lerp(0.72f, 1.0f, (p - 0.40f) / 0.04f);
        } else {
            open = 1.0f + 0.6f * smoothstep(0.44f, 1.0f, p);
        }
        float riseH = clamp01(p / 0.04f);
        if (p > 0.62f) {
            riseH *= (1f - 0.55f * smoothstep(0.62f, 1f, p));
        }
        float flowerAlpha = appear * (1f - smoothstep(0.65f, 1.0f, p));

        float baseA = appear * (1f - smoothstep(0.48f, 0.56f, p));
        if (baseA > 0f) {
            float pulse = 0.7f + 0.3f * (float) Math.sin(p * 12.0);
            band(b, m, cx, cz, cy, 0.0, radius * 1.05, segmentsFor(radius, detail),
                    deep[0], deep[1], deep[2], 0.04f * baseA * pulse, 0.09f * baseA);
            polygonRing(b, m, cx, cz, cy, radius * 0.92, 6, rot * 0.5f, hw, red, 0.35f * baseA);
            tickRing(b, m, cx, cz, cy, radius * 0.74, 0.28, 36, p * 0.4f * TAU, 0.04, red, 0.32f * baseA, detail);
            tickRing(b, m, cx, cz, cy, radius * 0.58, 0.20, 24, -p * 0.5f * TAU, 0.035, deep, 0.28f * baseA, detail);
            for (int i = 0; i < 3; i++) {
                float ph = frac(p * 0.9f + i / 3f);
                double rr = radius * ph;
                if (rr > 0.3) {
                    glowRing(b, m, cx, cz, cy, rr, segmentsFor(rr, detail), red,
                            0f, 0.13f * baseA * (1f - ph), 0.05, 0.40);
                }
            }
            starField(b, m, cx, cz, cy, radius * 0.95, 16, p,
                    (float) (radius * 0.022 + 0.035), red, 0.4f * baseA, detail);
        }

        drawAeoniaFlower(b, m, cx, cy, cz, radius, open, riseH, flowerAlpha, rot, detail);

        if (p >= 0.40f && p < 0.52f) {
            float kf = clamp01((p - 0.40f) / 0.04f) * (1f - smoothstep(0.46f, 0.52f, p));
            double coreH = radius * 0.95 * riseH * 0.16;
            // 花瓣这时已经画完，用 SCRATCH 不冲突
            VisualColor.mixInto(SCRATCH, red, hot, 0.7f);
            drawOrb(b, m, cx, cy + coreH, cz, radius * (0.10 + 0.18 * kf), SCRATCH, 0.9f * appear);
        }

        float burst = clamp01((p - 0.42f) / 0.30f);
        if (burst > 0f) {
            float bfade = 1f - burst;
            double rr = radius * 1.9 * easeOutCubic(burst);
            glowRing(b, m, cx, cz, cy, rr, segmentsFor(rr, detail), red,
                    0.85f * bfade, 0.42f * bfade, 0.10, 0.70);
            glowRing(b, m, cx, cz, cy, rr * 0.74, segmentsFor(rr, detail), deep,
                    0.6f * bfade, 0.28f * bfade, 0.07, 0.50);
            float b2 = clamp01((p - 0.47f) / 0.28f);
            if (b2 > 0f) {
                double rr2 = radius * 1.45 * easeOutCubic(b2);
                glowRing(b, m, cx, cz, cy, rr2, segmentsFor(rr2, detail), red,
                        0.45f * (1f - b2), 0.2f * (1f - b2), 0.06, 0.45);
            }
            if (burst < 0.55f) {
                float rf = 1f - burst / 0.55f;
                rays(b, m, cx, cz, cy, radius * 0.2, radius * 1.7 * easeOutCubic(burst), 16,
                        p * 0.2f, hw, deep, 0.6f * rf, 0f, detail);
            }
            if (burst < 0.15f) {
                float flash = 1f - burst / 0.15f;
                band(b, m, cx, cz, cy, 0.0, radius * 0.9, segmentsFor(radius, detail),
                        hot[0], hot[1], hot[2], 0.5f * flash, 0.0f);
            }
        }

        float ember = smoothstep(0.65f, 0.75f, p) * (1f - smoothstep(0.95f, 1f, p));
        if (ember > 0f) {
            double rr = radius * 2.2;
            band(b, m, cx, cz, cy, 0.0, rr, segmentsFor(rr, detail),
                    deep[0], deep[1], deep[2], 0.0f, 0.15f * ember);
            for (int i = 0; i < 2; i++) {
                float ph = frac(p * 2.5f + i * 0.5f);
                double rrr = radius * 2.2 * ph;
                if (rrr > 0.3) {
                    glowRing(b, m, cx, cz, cy, rrr, segmentsFor(rrr, detail), deep,
                            0f, 0.10f * ember * (1f - ph), 0.04, 0.28);
                }
            }
            starField(b, m, cx, cz, cy, radius * 1.8, 12, p,
                    (float) (radius * 0.02 + 0.03), deep, 0.32f * ember, detail);
        }
    }

    private static void drawAeoniaFlower(BufferBuilder b, Matrix4f m, double cx, double cy, double cz,
                                         double radius, float open, float riseH, float flowerAlpha,
                                         float rot, float detail) {
        if (flowerAlpha <= 0.01f || riseH <= 0.01f) {
            return;
        }
        // 只读常量，drawPetal 会跨整个循环反复读取，绝不可传入可写缓冲
        final float[] deep = C_SCARLET_DEEP;
        final float[] red = C_SCARLET;
        final float[] hot = C_SCARLET_HOT;
        double l = radius * 0.95 * riseH;

        int petalSeg = VisualLod.scaleSegments(PETAL_SEGMENTS, PETAL_SEGMENTS_MIN, detail);

        drawPetalLayer(b, m, cx, cy, cz, 8, l * 1.00, radius * 0.24, deg2rad(82), open, rot,
                deep, red, red, flowerAlpha, petalSeg);
        drawPetalLayer(b, m, cx, cy, cz, 7, l * 0.78, radius * 0.21, deg2rad(64), open, rot + 0.34f,
                deep, red, hot, flowerAlpha * 0.96f, petalSeg);
        drawPetalLayer(b, m, cx, cy, cz, 6, l * 0.56, radius * 0.18, deg2rad(48), open, rot + 0.66f,
                red, red, hot, flowerAlpha * 0.92f, petalSeg);
        drawPetalLayer(b, m, cx, cy, cz, 5, l * 0.38, radius * 0.14, deg2rad(34), open, rot + 0.95f,
                red, hot, hot, flowerAlpha * 0.90f, petalSeg);
        if (VisualLod.keepLayer(detail, PETAL_INNER_LAYER_KEEP_THRESHOLD)) {
            drawPetalLayer(b, m, cx, cy, cz, 6, l * 0.24, radius * 0.08, deg2rad(20), open * 0.5f, rot + 0.15f,
                    red, hot, hot, flowerAlpha, petalSeg);
        }
        // 花瓣都画完了，用 SCRATCH 不冲突
        VisualColor.mixInto(SCRATCH, red, hot, 0.5f);
        drawOrb(b, m, cx, cy + l * 0.12, cz, radius * 0.06, SCRATCH, 0.7f * flowerAlpha);
    }

    // deep / mid / tip 只能传只读常量，drawPetal 的脊线循环里会反复读
    private static void drawPetalLayer(BufferBuilder b, Matrix4f m, double cx, double cy, double cz,
                                       int petals, double length, double maxWidth,
                                       float fullAngle, float open, float baseRot,
                                       float[] deep, float[] mid, float[] tip, float alphaMul, int seg) {
        float budAngle = deg2rad(12);
        float baseAngle = budAngle + open * (fullAngle - budAngle);
        float curlAngle = deg2rad(12) + deg2rad(28) * open;
        for (int i = 0; i < petals; i++) {
            float az = baseRot + TAU * i / petals;
            drawPetal(b, m, cx, cy, cz, az, baseAngle, curlAngle, length, maxWidth, deep, mid, tip, alphaMul, seg);
        }
    }

    private static void drawPetal(BufferBuilder b, Matrix4f m, double cx, double cy, double cz,
                                  float azimuth, float baseAngle, float curlAngle,
                                  double length, double maxWidth,
                                  float[] deep, float[] mid, float[] tip, float alphaMul, int seg) {
        double cosA = Math.cos(azimuth), sinA = Math.sin(azimuth);
        double wx = -sinA, wz = cosA;

        // 缓冲按 PETAL_SEGMENTS 定长，细分调大了忘同步时降级，不越界
        if (seg > PETAL_SEGMENTS) {
            seg = PETAL_SEGMENTS;
        }

        final double[] hor = PETAL_HOR;
        final double[] ver = PETAL_VER;
        double h = 0, v = 0;
        double ds = length / seg;
        for (int i = 0; i <= seg; i++) {
            hor[i] = h;
            ver[i] = v;
            double u = (double) i / seg;
            double ang = baseAngle + curlAngle * u;
            h += Math.sin(ang) * ds;
            v += Math.cos(ang) * ds;
        }

        float[] colPrev = PETAL_COL_A;
        float[] colCur = PETAL_COL_B;
        petalColorInto(colPrev, 0.0, deep, mid, tip);

        for (int i = 0; i < seg; i++) {
            double u0 = (double) i / seg;
            double u1 = (double) (i + 1) / seg;
            double w0 = petalWidth(u0) * maxWidth * 0.5;
            double w1 = petalWidth(u1) * maxWidth * 0.5;

            double mx0 = cx + hor[i] * cosA, mz0 = cz + hor[i] * sinA, my0 = cy + ver[i];
            double mx1 = cx + hor[i + 1] * cosA, mz1 = cz + hor[i + 1] * sinA, my1 = cy + ver[i + 1];

            float l0x = (float) (mx0 - wx * w0), l0y = (float) my0, l0z = (float) (mz0 - wz * w0);
            float r0x = (float) (mx0 + wx * w0), r0y = (float) my0, r0z = (float) (mz0 + wz * w0);
            float l1x = (float) (mx1 - wx * w1), l1y = (float) my1, l1z = (float) (mz1 - wz * w1);
            float r1x = (float) (mx1 + wx * w1), r1y = (float) my1, r1z = (float) (mz1 + wz * w1);

            petalColorInto(colCur, u1, deep, mid, tip);
            float a0 = petalAlpha(u0) * alphaMul;
            float a1 = petalAlpha(u1) * alphaMul;

            b.vertex(m, l0x, l0y, l0z).color(colPrev[0], colPrev[1], colPrev[2], a0).endVertex();
            b.vertex(m, r0x, r0y, r0z).color(colPrev[0], colPrev[1], colPrev[2], a0).endVertex();
            b.vertex(m, r1x, r1y, r1z).color(colCur[0], colCur[1], colCur[2], a1).endVertex();

            b.vertex(m, l0x, l0y, l0z).color(colPrev[0], colPrev[1], colPrev[2], a0).endVertex();
            b.vertex(m, r1x, r1y, r1z).color(colCur[0], colCur[1], colCur[2], a1).endVertex();
            b.vertex(m, l1x, l1y, l1z).color(colCur[0], colCur[1], colCur[2], a1).endVertex();

            float[] tmp = colPrev;
            colPrev = colCur;
            colCur = tmp;
        }
    }

    private static void drawOrb(BufferBuilder b, Matrix4f m, double cx, double cy, double cz,
                                double size, float[] col, float alpha) {
        float r = col[0], g = col[1], bb = col[2];
        float cxf = (float) cx, cyf = (float) cy, czf = (float) cz, s = (float) size;

        float e0x = cxf + s, e0z = czf;
        float e1x = cxf, e1z = czf + s;
        float e2x = cxf - s, e2z = czf;
        float e3x = cxf, e3z = czf - s;

        orbSlice(b, m, cxf, cyf, czf, s, e0x, e0z, e1x, e1z, r, g, bb, alpha);
        orbSlice(b, m, cxf, cyf, czf, s, e1x, e1z, e2x, e2z, r, g, bb, alpha);
        orbSlice(b, m, cxf, cyf, czf, s, e2x, e2z, e3x, e3z, r, g, bb, alpha);
        orbSlice(b, m, cxf, cyf, czf, s, e3x, e3z, e0x, e0z, r, g, bb, alpha);
    }

    private static void orbSlice(BufferBuilder b, Matrix4f m,
                                 float cxf, float cyf, float czf, float s,
                                 float ax, float az, float dx, float dz,
                                 float r, float g, float bb, float alpha) {
        float edge = alpha * 0.55f;
        b.vertex(m, cxf, cyf + s, czf).color(r, g, bb, alpha).endVertex();
        b.vertex(m, ax, cyf, az).color(r, g, bb, edge).endVertex();
        b.vertex(m, dx, cyf, dz).color(r, g, bb, edge).endVertex();
        b.vertex(m, cxf, cyf - s, czf).color(r, g, bb, alpha).endVertex();
        b.vertex(m, dx, cyf, dz).color(r, g, bb, edge).endVertex();
        b.vertex(m, ax, cyf, az).color(r, g, bb, edge).endVertex();
    }

    private static double petalWidth(double u) {
        return Math.sin(Math.PI * Math.pow(u, 0.65));
    }

    private static void petalColorInto(float[] dst, double u, float[] deep, float[] mid, float[] tip) {
        if (u < 0.5) {
            VisualColor.mixInto(dst, deep, mid, (float) (u / 0.5));
            return;
        }
        VisualColor.mixInto(dst, mid, tip, (float) ((u - 0.5) / 0.5) * 0.7f);
    }

    private static float petalAlpha(double u) {
        return 0.5f + 0.45f * (float) Math.sin(Math.PI * u);
    }

    private static void drawFrenziedFlame(BufferBuilder b, Matrix4f m,
                                          double cx, double cy, double cz, double radius, float p, float detail) {
        final float[] yellow = C_FRENZY_YELLOW;
        final float[] orange = C_FRENZY_ORANGE;
        final float[] hot = C_FRENZY_WHITE;
        double hw = lineHalf(radius);
        float appear = clamp01(p / 0.015f);

        float pre = appear * (1f - smoothstep(0.40f, 0.46f, p));
        if (pre > 0f) {
            float spin = p * 5f * TAU;
            float flick = 0.55f + 0.45f * (float) Math.sin(p * 60.0);

            band(b, m, cx, cz, cy, 0.0, radius * 1.0, segmentsFor(radius, detail),
                    orange[0] * 0.6f, orange[1] * 0.45f, orange[2] * 0.35f, 0.03f * pre, 0.08f * pre);
            float wobble = (float) (Math.sin(p * 35.0) * 0.05);
            polygonRing(b, m, cx, cz, cy, radius * (0.30 + wobble), 7, spin * 0.5f, hw, yellow, 0.4f * pre * flick);

            // 按步长抽，截断会只朝一侧喷
            final int n = 18;
            int drawnTongues = VisualLod.scale(n, detail);
            int tongueStep = Math.max(1, n / drawnTongues);
            for (int i = 0; i < n; i += tongueStep) {
                double base = TAU * i / n;
                double jitter = Math.sin(p * 48.0 + i * 1.7) * 0.16 + Math.sin(p * 29.0 + i * 3.1) * 0.10;
                double ang = base + jitter;
                double lenPulse = 0.55 + 0.45 * Math.abs(Math.sin(p * 8.0 + i * 0.9));
                double len = radius * lenPulse;
                double cos = Math.cos(ang), sin = Math.sin(ang);
                double ix = cx + cos * radius * 0.08, iz = cz + sin * radius * 0.08;
                double mx = cx + cos * len * 0.55, mz = cz + sin * len * 0.55;
                double ox = cx + cos * len, oz = cz + sin * len;
                line(b, m, ix, iz, mx, mz, cy, hw, yellow[0], yellow[1], yellow[2], 0.90f * pre, 0.70f * pre);
                line(b, m, mx, mz, ox, oz, cy, hw * 0.8, orange[0], orange[1], orange[2], 0.70f * pre, 0.06f * pre);
                if (len > radius * 0.45) {
                    for (int s = -1; s <= 1; s += 2) {
                        double fang = ang + s * 0.38;
                        double fox = ox + Math.cos(fang) * len * 0.28;
                        double foz = oz + Math.sin(fang) * len * 0.28;
                        line(b, m, ox, oz, fox, foz, cy, hw * 0.6, orange[0], orange[1], orange[2], 0.5f * pre, 0f);
                    }
                }
            }
            starPolygon(b, m, cx, cz, cy, radius * 0.30, 6, 2, spin, hw, yellow, 0.65f * pre * flick);
            starPolygon(b, m, cx, cz, cy, radius * 0.22, 5, 2, -spin * 1.3f, hw, orange, 0.55f * pre * flick);
            starPolygon(b, m, cx, cz, cy, radius * 0.15, 7, 3, spin * 1.6f, hw, hot, 0.45f * pre * flick);
            starField(b, m, cx, cz, cy, radius * 0.95, 22, p * 1.5f,
                    (float) (radius * 0.025 + 0.035), yellow, 0.5f * pre, detail);
            VisualColor.mixInto(SCRATCH, yellow, hot, 0.4f + 0.3f * flick);
            spark(b, m, cx, cz, cy, (float) (radius * 0.12 + 0.05), SCRATCH, 0.8f * pre);
        }

        if (p >= 0.38f && p < 0.46f) {
            float kf = clamp01((p - 0.38f) / 0.06f);
            float coreSize = (float) (radius * (0.12 + 0.28 * easeOutCubic(kf)));
            VisualColor.mixInto(SCRATCH, yellow, hot, kf);
            spark(b, m, cx, cz, cy, coreSize, SCRATCH, 0.95f * appear);
            rays(b, m, cx, cz, cy, radius * (1.0 - 0.6 * kf), radius * 0.2, 14,
                    p * 2.5f, hw, hot, 0.1f, 0.6f * kf * appear, detail);
        }

        float burst = clamp01((p - 0.42f) / 0.28f);
        if (burst > 0f) {
            float cfade = 1f - burst;
            double rr = radius * 1.75 * easeOutCubic(burst);
            glowRing(b, m, cx, cz, cy, rr, segmentsFor(rr, detail), orange,
                    0.85f * cfade, 0.42f * cfade, 0.09, 0.60);
            glowRing(b, m, cx, cz, cy, rr * 0.72, segmentsFor(rr, detail), yellow,
                    0.60f * cfade, 0.28f * cfade, 0.06, 0.45);
            float b2 = clamp01((p - 0.47f) / 0.26f);
            if (b2 > 0f) {
                double rr2 = radius * 1.35 * easeOutCubic(b2);
                glowRing(b, m, cx, cz, cy, rr2, segmentsFor(rr2, detail), orange,
                        0.5f * (1f - b2), 0.22f * (1f - b2), 0.05, 0.40);
            }
            if (burst < 0.55f) {
                float rf = 1f - burst / 0.55f;
                rays(b, m, cx, cz, cy, radius * 0.2, radius * 1.6 * easeOutCubic(burst), 18,
                        p * 0.3f, hw, orange, 0.6f * rf, 0f, detail);
            }
            if (burst < 0.16f) {
                float flash = 1f - burst / 0.16f;
                VisualColor.mixInto(SCRATCH, yellow, hot, 0.7f);
                spark(b, m, cx, cz, cy, (float) (radius * 0.55 + 0.4), SCRATCH, 0.95f * flash);
                glowRing(b, m, cx, cz, cy, radius * 0.7, segmentsFor(radius, detail), hot,
                        0.75f * flash, 0.35f * flash, 0.12, 0.5);
            }
        }

        float emberOut = smoothstep(0.65f, 0.75f, p) * (1f - smoothstep(0.93f, 1f, p));
        if (emberOut > 0f) {
            final int n = 18;
            int drawnEmber = VisualLod.scale(n, detail);
            int emberStep = Math.max(1, n / drawnEmber);
            for (int i = 0; i < n; i += emberStep) {
                double ang = TAU * i / n + Math.sin(i * 1.7) * 0.1;
                double len = radius * 0.85;
                double cos = Math.cos(ang), sin = Math.sin(ang);
                line(b, m, cx + cos * radius * 0.08, cz + sin * radius * 0.08,
                        cx + cos * len, cz + sin * len, cy, hw * 0.7,
                        orange[0] * 0.5f, orange[1] * 0.4f, orange[2] * 0.35f, 0.3f * emberOut, 0f);
            }
            float flick = 0.4f + 0.6f * (float) Math.abs(Math.sin(p * 28.0));
            starField(b, m, cx, cz, cy, radius * 0.8, 10, p,
                    (float) (radius * 0.02 + 0.03), orange, 0.3f * emberOut * flick, detail);
        }
    }

    private static void drawGeneric(BufferBuilder b, Matrix4f m,
                                    double cx, double cy, double cz, double radius, float p, float detail) {
        float fade = fadeInOut(p, 0.15f, 0.60f);
        if (fade <= 0f) {
            return;
        }
        final float[] c = C_GENERIC_BLUE;
        double expand = easeOutCubic(clamp01(p / 0.60f));
        glowRing(b, m, cx, cz, cy, radius * expand, segmentsFor(radius, detail), c,
                0.70f * fade, 0.30f * fade, 0.06, 0.40);
        glowRing(b, m, cx, cz, cy, radius * 0.55 * expand, segmentsFor(radius, detail), c,
                0.40f * fade, 0.18f * fade, 0.05, 0.30);
    }

    // radius 只管落地冲击环的大小，电柱粗细、高度看 LIGHTNING_* 常量
    private static void drawRedLightning(BufferBuilder b, Matrix4f m,
                                         double cx, double cy, double cz, double radius, float p,
                                         long seed, float detail) {
        float intensity = lightningIntensity(p, seed);
        if (intensity <= 0f) {
            return;
        }
        final float[] core = C_LIGHTNING_CORE;
        final float[] glow = C_LIGHTNING_GLOW;
        final float[] deep = C_LIGHTNING_DEEP;

        // 节点总按全段数生成，rng 推进次数和分叉锚点不受细节系数影响，远近骨架一致；底部两段不偏移，落点居中
        final int segs = LIGHTNING_SEGMENTS;
        final double[] nx = LIGHTNING_NX;
        final double[] ny = LIGHTNING_NY;
        final double[] nz = LIGHTNING_NZ;
        long s = seed;
        double walkX = 0, walkZ = 0;
        for (int i = 0; i <= segs; i++) {
            double frac = (double) i / segs;
            if (i >= 2) {
                s = rngNext(s);
                walkX += rngUnit(s) * LIGHTNING_WANDER;
                s = rngNext(s);
                walkZ += rngUnit(s) * LIGHTNING_WANDER;
                walkX = clampAbs(walkX, LIGHTNING_MAX_OFFSET);
                walkZ = clampAbs(walkZ, LIGHTNING_MAX_OFFSET);
            }
            nx[i] = cx + walkX;
            ny[i] = cy + LIGHTNING_HEIGHT * frac;
            nz[i] = cz + walkZ;
        }

        int drawnSegs = VisualLod.scaleSegments(segs, LIGHTNING_SEGMENTS_MIN, detail);
        int segStep = Math.max(1, segs / drawnSegs);

        if (VisualLod.keepLayer(detail, LIGHTNING_HALO_KEEP_THRESHOLD)) {
            for (int i = 0; i < segs; i += segStep) {
                int next = Math.min(i + segStep, segs);
                float aTop = 1f - 0.40f * (float) next / segs;
                lightningSegment(b, m, nx[i], ny[i], nz[i], nx[next], ny[next], nz[next],
                        LIGHTNING_HALO_HALF, deep, 0.30f * intensity, 0.30f * intensity * aTop);
            }
        }
        for (int i = 0; i < segs; i += segStep) {
            int next = Math.min(i + segStep, segs);
            float aTop = 1f - 0.35f * (float) next / segs;
            lightningSegment(b, m, nx[i], ny[i], nz[i], nx[next], ny[next], nz[next],
                    LIGHTNING_GLOW_HALF, glow, 0.72f * intensity, 0.72f * intensity * aTop);
        }
        for (int i = 0; i < segs; i += segStep) {
            int next = Math.min(i + segStep, segs);
            float aTop = 1f - 0.28f * (float) next / segs;
            lightningSegment(b, m, nx[i], ny[i], nz[i], nx[next], ny[next], nz[next],
                    LIGHTNING_CORE_HALF, core, 1.0f * intensity, 1.0f * intensity * aTop);
        }

        // 分叉截断尾部，不按步长抽：方向是随机的不是均布，保留的几条和全细节时逐点一致
        int drawnBranches = VisualLod.scale(LIGHTNING_BRANCHES, detail);
        int branchSegs = VisualLod.scaleSegments(
                LIGHTNING_BRANCH_SEGMENTS, LIGHTNING_BRANCH_SEGMENTS_MIN, detail);
        for (int k = 0; k < LIGHTNING_BRANCHES; k++) {
            s = rngNext(s);
            int anchor = 4 + (int) (rngFloat01(s) * (segs - 6));
            s = rngNext(s);
            if (k >= drawnBranches) {
                // rng 仍按原节奏推进（保持后续状态一致），但不绘制
                continue;
            }
            if (anchor < 1 || anchor >= segs) {
                continue;
            }
            drawLightningBranch(b, m, nx[anchor], ny[anchor], nz[anchor], s, intensity, core, glow, branchSegs);
        }

        double rr = radius * (0.40 + 0.55 * easeOutCubic(clamp01(p / 0.70f)));
        glowRing(b, m, cx, cz, cy, rr, segmentsFor(rr, detail), glow,
                0.85f * intensity, 0.5f * intensity, 0.12, 0.70);
        glowRing(b, m, cx, cz, cy, rr * 0.70, segmentsFor(rr, detail), deep,
                0.6f * intensity, 0.32f * intensity, 0.09, 0.50);
        float w2 = clamp01((p - 0.10f) / 0.55f);
        if (w2 > 0f && w2 < 1f) {
            double rr2 = radius * 1.05 * easeOutCubic(w2);
            glowRing(b, m, cx, cz, cy, rr2, segmentsFor(rr2, detail), glow,
                    0.45f * (1f - w2) * intensity, 0.22f * (1f - w2) * intensity, 0.07, 0.45);
        }
        band(b, m, cx, cz, cy, 0.0, radius * 0.85, segmentsFor(radius, detail),
                deep[0], deep[1], deep[2], 0.0f, 0.16f * intensity);
        if (p < 0.22f) {
            float flash = (0.22f - p) / 0.22f;
            band(b, m, cx, cz, cy, 0.0, radius * 0.95, segmentsFor(radius, detail),
                    core[0], core[1], core[2], 0.50f * flash, 0.0f);
            glowRing(b, m, cx, cz, cy, radius * 0.70, segmentsFor(radius, detail), core,
                    0.65f * flash, 0.35f * flash, 0.14, 0.55);
        }
        spark(b, m, cx, cz, cy, (float) (radius * 0.16 + 0.22), core, 1.0f * intensity);
    }

    private static void drawLightningBranch(BufferBuilder b, Matrix4f m,
                                            double ax, double ay, double az,
                                            long seed, float intensity, float[] core, float[] glow, int segs) {
        long s = seed;
        s = rngNext(s);
        double ang = rngFloat01(s) * TAU;
        s = rngNext(s);
        double vy = (rngFloat01(s) - 0.3) * 0.9;
        double dirX = Math.cos(ang), dirZ = Math.sin(ang);
        double step = LIGHTNING_BRANCH_STEP;

        double px = ax, py = ay, pz = az;
        for (int i = 0; i < segs; i++) {
            s = rngNext(s);
            double jitterX = rngUnit(s) * 0.4;
            s = rngNext(s);
            double jitterZ = rngUnit(s) * 0.4;
            double qx = px + dirX * step + jitterX;
            double qy = py + vy * step;
            double qz = pz + dirZ * step + jitterZ;
            // 淡出比例仍按原段数计算，保证削减后末端亮度与全细节时的对应段一致
            float fade = 1f - (float) i / LIGHTNING_BRANCH_SEGMENTS;
            float a = intensity * fade;
            lightningSegment(b, m, px, py, pz, qx, qy, qz, LIGHTNING_GLOW_HALF * 0.6, glow, 0.45f * a, 0.0f);
            lightningSegment(b, m, px, py, pz, qx, qy, qz, LIGHTNING_CORE_HALF * 0.7, core, 0.85f * a, 0.1f * a);
            px = qx;
            py = qy;
            pz = qz;
        }
    }

    // 沿世界 X、Z 各画一面，任意水平视角都看得见，不用 billboard；开了双面绘制，缠绕方向无所谓
    private static void lightningSegment(BufferBuilder b, Matrix4f m,
                                         double x1, double y1, double z1,
                                         double x2, double y2, double z2,
                                         double hw, float[] col, float a1, float a2) {
        float r = col[0], g = col[1], bb = col[2];
        quad(b, m,
                x1 - hw, y1, z1, x1 + hw, y1, z1,
                x2 + hw, y2, z2, x2 - hw, y2, z2,
                r, g, bb, a1, a2);
        quad(b, m,
                x1, y1, z1 - hw, x1, y1, z1 + hw,
                x2, y2, z2 + hw, x2, y2, z2 - hw,
                r, g, bb, a1, a2);
    }

    private static void quad(BufferBuilder b, Matrix4f m,
                             double ax, double ay, double az, double bx, double by, double bz,
                             double cxp, double cyp, double czp, double dx, double dy, double dz,
                             float r, float g, float bb, float aAB, float aCD) {
        b.vertex(m, (float) ax, (float) ay, (float) az).color(r, g, bb, aAB).endVertex();
        b.vertex(m, (float) bx, (float) by, (float) bz).color(r, g, bb, aAB).endVertex();
        b.vertex(m, (float) cxp, (float) cyp, (float) czp).color(r, g, bb, aCD).endVertex();

        b.vertex(m, (float) ax, (float) ay, (float) az).color(r, g, bb, aAB).endVertex();
        b.vertex(m, (float) cxp, (float) cyp, (float) czp).color(r, g, bb, aCD).endVertex();
        b.vertex(m, (float) dx, (float) dy, (float) dz).color(r, g, bb, aCD).endVertex();
    }

    // 刻意不叠高频抖动，看着像抽搐。明灭快慢看 p * 6.3，整段约两次，要更慢就调小；
    // seed 只用来错开不同闪电的相位
    private static float lightningIntensity(float p, long seed) {
        if (p >= 1f) {
            return 0f;
        }
        float body;
        if (p < 0.60f) {
            body = 1f;
        } else {
            float t = (p - 0.60f) / 0.40f;
            body = 1f - t * t;
        }
        float pulse = 0.72f + 0.28f * (float) Math.abs(Math.sin(p * 6.3 + (seed & 0x7)));
        return body * pulse;
    }

    // 单次调用 segs × 18 个顶点，是这里最大的顶点开销，segs 要传 segmentsFor(radius, detail) 的结果
    private static void glowRing(BufferBuilder b, Matrix4f m, double cx, double cz, double y,
                                 double radius, int segs, float[] col,
                                 float coreA, float glowA, double coreHalf, double glowSpread) {
        if (radius < 0.05) {
            return;
        }
        float r = col[0], g = col[1], bb = col[2];
        band(b, m, cx, cz, y, radius + coreHalf, radius + coreHalf + glowSpread, segs, r, g, bb, glowA, 0f);
        band(b, m, cx, cz, y, Math.max(0.0, radius - coreHalf - glowSpread), radius - coreHalf, segs,
                r, g, bb, 0f, glowA);
        band(b, m, cx, cz, y, Math.max(0.0, radius - coreHalf), radius + coreHalf, segs, r, g, bb, coreA, coreA);
    }

    private static void band(BufferBuilder builder, Matrix4f m, double cx, double cz, double cy,
                             double rInner, double rOuter, int segments,
                             float r, float g, float b, float alphaInner, float alphaOuter) {
        float y = (float) cy;
        for (int i = 0; i < segments; i++) {
            double a0 = (Math.PI * 2 * i) / segments;
            double a1 = (Math.PI * 2 * (i + 1)) / segments;
            float cos0 = (float) Math.cos(a0), sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1), sin1 = (float) Math.sin(a1);

            float ox0 = (float) (cx + rOuter * cos0), oz0 = (float) (cz + rOuter * sin0);
            float ox1 = (float) (cx + rOuter * cos1), oz1 = (float) (cz + rOuter * sin1);
            float ix0 = (float) (cx + rInner * cos0), iz0 = (float) (cz + rInner * sin0);
            float ix1 = (float) (cx + rInner * cos1), iz1 = (float) (cz + rInner * sin1);

            builder.vertex(m, ox0, y, oz0).color(r, g, b, alphaOuter).endVertex();
            builder.vertex(m, ox1, y, oz1).color(r, g, b, alphaOuter).endVertex();
            builder.vertex(m, ix1, y, iz1).color(r, g, b, alphaInner).endVertex();

            builder.vertex(m, ox0, y, oz0).color(r, g, b, alphaOuter).endVertex();
            builder.vertex(m, ix1, y, iz1).color(r, g, b, alphaInner).endVertex();
            builder.vertex(m, ix0, y, iz0).color(r, g, b, alphaInner).endVertex();
        }
    }

    private static void line(BufferBuilder builder, Matrix4f m,
                             double x1, double z1, double x2, double z2, double y,
                             double hw, float r, float g, float b, float a1, float a2) {
        double dx = x2 - x1, dz = z2 - z1;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0e-6) {
            return;
        }
        double nx = -dz / len * hw;
        double nz = dx / len * hw;
        float yf = (float) y;
        float ax1 = (float) (x1 + nx), az1 = (float) (z1 + nz);
        float ax2 = (float) (x1 - nx), az2 = (float) (z1 - nz);
        float bx1 = (float) (x2 + nx), bz1 = (float) (z2 + nz);
        float bx2 = (float) (x2 - nx), bz2 = (float) (z2 - nz);

        builder.vertex(m, ax1, yf, az1).color(r, g, b, a1).endVertex();
        builder.vertex(m, bx1, yf, bz1).color(r, g, b, a2).endVertex();
        builder.vertex(m, bx2, yf, bz2).color(r, g, b, a2).endVertex();

        builder.vertex(m, ax1, yf, az1).color(r, g, b, a1).endVertex();
        builder.vertex(m, bx2, yf, bz2).color(r, g, b, a2).endVertex();
        builder.vertex(m, ax2, yf, az2).color(r, g, b, a1).endVertex();
    }

    private static void spark(BufferBuilder builder, Matrix4f m, double px, double pz, double y,
                              float size, float[] col, float alpha) {
        float r = col[0], g = col[1], b = col[2];
        float yf = (float) y;
        float cxF = (float) px, czF = (float) pz;

        float p0x = cxF, p0z = czF - size;
        float p1x = cxF + size, p1z = czF;
        float p2x = cxF, p2z = czF + size;
        float p3x = cxF - size, p3z = czF;

        sparkTri(builder, m, cxF, yf, czF, p0x, p0z, p1x, p1z, r, g, b, alpha);
        sparkTri(builder, m, cxF, yf, czF, p1x, p1z, p2x, p2z, r, g, b, alpha);
        sparkTri(builder, m, cxF, yf, czF, p2x, p2z, p3x, p3z, r, g, b, alpha);
        sparkTri(builder, m, cxF, yf, czF, p3x, p3z, p0x, p0z, r, g, b, alpha);
    }

    private static void sparkTri(BufferBuilder builder, Matrix4f m,
                                 float cx, float y, float cz,
                                 float ax, float az, float bx, float bz,
                                 float r, float g, float b, float alpha) {
        builder.vertex(m, cx, y, cz).color(r, g, b, alpha).endVertex();
        builder.vertex(m, ax, y, az).color(r, g, b, 0f).endVertex();
        builder.vertex(m, bx, y, bz).color(r, g, b, 0f).endVertex();
    }

    // 按步长抽，不能截断，截断会只朝一侧喷；角度基准用原始 count，保留下来的线方位不变
    private static void rays(BufferBuilder b, Matrix4f m, double cx, double cz, double y,
                             double rInner, double rOuter, int count, float rotation, double hw,
                             float[] col, float alphaInner, float alphaOuter, float detail) {
        int drawn = VisualLod.scale(count, detail);
        int step = Math.max(1, count / drawn);
        for (int i = 0; i < count; i += step) {
            double ang = rotation + (Math.PI * 2 * i) / count;
            double cos = Math.cos(ang), sin = Math.sin(ang);
            double ix = cx + rInner * cos, iz = cz + rInner * sin;
            double ox = cx + rOuter * cos, oz = cz + rOuter * sin;
            line(b, m, ix, iz, ox, oz, y, hw, col[0], col[1], col[2], alphaInner, alphaOuter);
        }
    }

    private static void polygonRing(BufferBuilder b, Matrix4f m, double cx, double cz, double y,
                                    double radius, int sides, float rotation, double hw,
                                    float[] col, float alpha) {
        double prevX = 0, prevZ = 0;
        for (int i = 0; i <= sides; i++) {
            double ang = rotation + (Math.PI * 2 * i) / sides;
            double x = cx + radius * Math.cos(ang);
            double z = cz + radius * Math.sin(ang);
            if (i > 0) {
                line(b, m, prevX, prevZ, x, z, y, hw, col[0], col[1], col[2], alpha, alpha);
            }
            prevX = x;
            prevZ = z;
        }
    }

    private static void starPolygon(BufferBuilder b, Matrix4f m, double cx, double cz, double y,
                                    double radius, int points, int step, float rotation, double hw,
                                    float[] col, float alpha) {
        for (int i = 0; i < points; i++) {
            double a1 = rotation + (Math.PI * 2 * i) / points;
            double a2 = rotation + (Math.PI * 2 * ((i + step) % points)) / points;
            double x1 = cx + radius * Math.cos(a1), z1 = cz + radius * Math.sin(a1);
            double x2 = cx + radius * Math.cos(a2), z2 = cz + radius * Math.sin(a2);
            line(b, m, x1, z1, x2, z2, y, hw, col[0], col[1], col[2], alpha, alpha);
        }
    }

    private static void tickRing(BufferBuilder b, Matrix4f m, double cx, double cz, double y,
                                 double rStart, double length, int count, float rotation, double hw,
                                 float[] col, float alpha, float detail) {
        double rEnd = rStart + length;
        int drawn = VisualLod.scale(count, detail);
        int step = Math.max(1, count / drawn);
        for (int k = 0; k < count; k += step) {
            double ang = rotation + (Math.PI * 2 * k) / count;
            double cos = Math.cos(ang), sin = Math.sin(ang);
            double ix = cx + rStart * cos, iz = cz + rStart * sin;
            double ox = cx + rEnd * cos, oz = cz + rEnd * sin;
            line(b, m, ix, iz, ox, oz, y, hw, col[0], col[1], col[2], alpha * 0.5f, alpha);
        }
    }

    // 直接减数量（截断尾部）没问题：黄金角螺旋（i × 2.399963）的前 N 个本身就铺满整个圆面。
    // 换成 sqrt(i / 总数) 这类分布就得按步长抽
    private static void starField(BufferBuilder b, Matrix4f m, double cx, double cz, double y,
                                  double radius, int count, float time, float size,
                                  float[] col, float baseAlpha, float detail) {
        int drawn = VisualLod.scale(count, detail);
        for (int i = 0; i < drawn; i++) {
            double ang = i * 2.399963;
            double fr = (i * 0.6180339) - Math.floor(i * 0.6180339);
            double rr = radius * (0.15 + 0.82 * fr);
            double px = cx + rr * Math.cos(ang);
            double pz = cz + rr * Math.sin(ang);
            float tw = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(time * 6.0 + i * 1.7));
            spark(b, m, px, pz, y, size, col, baseAlpha * tw);
        }
    }

    // 混色一律走 VisualColor.mixInto 加复用缓冲，别写返回新数组的版本，这里每帧调用很密

    private static float deg2rad(double deg) {
        return (float) (deg * Math.PI / 180.0);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * clamp01(t);
    }

    private static double lineHalf(double radius) {
        return Math.max(0.04, radius * 0.012);
    }

    private static int segmentsFor(double radius) {
        int v = (int) (radius * 3);
        if (v < 36) {
            return 36;
        }
        return Math.min(v, 72);
    }

    private static int segmentsFor(double radius, float detail) {
        return VisualLod.scaleSegments(segmentsFor(radius), RING_SEGMENTS_MIN, detail);
    }

    private static float fadeInOut(float p, float inEnd, float outStart) {
        float fi = clamp01(p / inEnd);
        float fo = 1f - smoothstep(outStart, 1f, p);
        return fi * fo;
    }

    private static float smoothstep(float e0, float e1, float x) {
        if (e1 <= e0) {
            return x < e0 ? 0f : 1f;
        }
        float t = clamp01((x - e0) / (e1 - e0));
        return t * t * (3f - 2f * t);
    }

    private static double easeOutCubic(double t) {
        double inv = 1.0 - t;
        return 1.0 - inv * inv * inv;
    }

    private static float frac(float x) {
        return x - (float) Math.floor(x);
    }

    private static float clamp01(float v) {
        if (v < 0f) {
            return 0f;
        }
        return Math.min(v, 1f);
    }

    private static long rngNext(long s) {
        s ^= s << 13;
        s ^= s >>> 7;
        s ^= s << 17;
        return s;
    }

    private static float rngFloat01(long s) {
        return ((s >>> 40) & 0xFFFFFFL) / (float) 0x1000000;
    }

    private static double rngUnit(long s) {
        return rngFloat01(s) * 2.0 - 1.0;
    }

    private static double clampAbs(double v, double max) {
        if (v > max) {
            return max;
        }
        if (v < -max) {
            return -max;
        }
        return v;
    }
}
