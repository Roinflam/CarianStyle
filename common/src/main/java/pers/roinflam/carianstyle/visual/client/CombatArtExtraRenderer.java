package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.client.RenderLevelStageEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.joml.Matrix4f;
import pers.roinflam.carianstyle.network.CombatArtEffectPacket;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 和 CombatArtEffectRenderer 订阅同一阶段、自己筛这六个类型：那边遇到不认识的类型不画；两边共用 VisualBatch 的缓冲，还是一次 draw call。
// 居合、回旋、水鸟都是水平横扫的弧，这六个一个都不用水平弧，靠方向或形状区分。
// 包里只有脚底坐标，胸口一律用名义高度 CHEST_HEIGHT，高大或矮小的生物会偏一点，不值得为此在包里多塞一个字段。
// 角度均布的元素按步长抽取不截断；狮子斩的三道、二连斩的两道、盾击的竖直墙和起手爆闪不削，三道削成两道就成了二连斩。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class CombatArtExtraRenderer {

    private static final double CULL = 64.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);
    // 防 z-fighting
    private static final float Y_OFFSET = 0.02f;

    private static final float CHEST_HEIGHT = 1.0f;

    // 不设下限的话贴脸时会被当成远处的小东西降细节
    private static final double MIN_VISUAL_RADIUS = 2.0;

    private static final float FLASH_WINDOW = 0.18f;
    private static final float FLASH_SIZE_RATIO = 0.62f;
    private static final float FLASH_ALPHA = 0.95f;

    private static final int FLASH_WHITE = 0xFFFFFF;

    private static final int STEEL_WHITE = 0xF0F4F8;
    private static final int STEEL_GRAY = 0x9AA4B0;
    private static final int STEEL_DEEP = 0x3C4450;

    private static final int CLAW_WHITE = 0xFFE8C8;
    private static final int CLAW_GOLD = 0xE08030;
    private static final int CLAW_DEEP = 0x7A2A10;

    private static final int SLASH_EDGE = 0xFFFFFF;
    private static final int SLASH_STEEL = 0xB8C8DC;
    private static final int SLASH_SHADOW = 0x5A6E8A;

    private static final int LUNGE_EDGE = 0xFFF0DC;
    private static final int LUNGE_DUST = 0xD8A860;
    private static final int LUNGE_DEEP = 0x8A6A3A;

    private static final int PARRY_SPARK = 0xFFFFFF;
    private static final int PARRY_GOLD = 0xFFC96B;
    private static final int PARRY_DEEP = 0x9A6A20;

    private static final int BASH_WHITE = 0xF4F4F0;
    private static final int BASH_GRAY = 0xA8A49A;
    private static final int BASH_DEEP = 0x5A564E;

    // C_ 开头的是类加载时解包一次、一直复用的颜色数组，只读：传给 VisualColor.*Into 当 dst 会把这个配色永久改掉
    private static final float[] C_FLASH = VisualColor.constant(FLASH_WHITE);
    private static final float[] C_STEEL_WHITE = VisualColor.constant(STEEL_WHITE);
    private static final float[] C_STEEL_GRAY = VisualColor.constant(STEEL_GRAY);
    private static final float[] C_STEEL_DEEP = VisualColor.constant(STEEL_DEEP);
    private static final float[] C_CLAW_WHITE = VisualColor.constant(CLAW_WHITE);
    private static final float[] C_CLAW_GOLD = VisualColor.constant(CLAW_GOLD);
    private static final float[] C_CLAW_DEEP = VisualColor.constant(CLAW_DEEP);
    private static final float[] C_SLASH_EDGE = VisualColor.constant(SLASH_EDGE);
    private static final float[] C_SLASH_STEEL = VisualColor.constant(SLASH_STEEL);
    private static final float[] C_SLASH_SHADOW = VisualColor.constant(SLASH_SHADOW);
    private static final float[] C_LUNGE_EDGE = VisualColor.constant(LUNGE_EDGE);
    private static final float[] C_LUNGE_DUST = VisualColor.constant(LUNGE_DUST);
    private static final float[] C_LUNGE_DEEP = VisualColor.constant(LUNGE_DEEP);
    private static final float[] C_PARRY_SPARK = VisualColor.constant(PARRY_SPARK);
    private static final float[] C_PARRY_GOLD = VisualColor.constant(PARRY_GOLD);
    private static final float[] C_PARRY_DEEP = VisualColor.constant(PARRY_DEEP);
    private static final float[] C_BASH_WHITE = VisualColor.constant(BASH_WHITE);
    private static final float[] C_BASH_GRAY = VisualColor.constant(BASH_GRAY);
    private static final float[] C_BASH_DEEP = VisualColor.constant(BASH_DEEP);

    private static final int RING_SEGMENTS_MIN = 12;
    private static final int PLANE_RING_SEGMENTS_MIN = 10;
    private static final float SHARD_KEEP_THRESHOLD = 0.35f;
    private static final float SPARK_KEEP_THRESHOLD = 0.4f;
    private static final float THRUST_KEEP_THRESHOLD = 0.45f;
    private static final float AFTERIMAGE_KEEP_THRESHOLD = 0.5f;

    private static final int SHARD_COUNT = 6;
    private static final float SHARD_HALF_HEIGHT = 0.62f;
    private static final float SHARD_HALF_WIDTH = 0.16f;
    private static final float SHARD_START_RATIO = 0.3f;
    private static final float SHARD_PUSH_RATIO = 0.85f;
    private static final float SHARD_PUSH_WINDOW = 0.55f;
    private static final float INDOMITABLE_RING_HALF = 0.14f;

    // 三道是狮子斩的样子，不削
    private static final int CLAW_COUNT = 3;
    private static final int CLAW_SEGMENTS = 8;
    private static final float CLAW_GAP = 0.26f;
    private static final float CLAW_STAGGER = 0.05f;
    private static final float CLAW_SWEEP_RATIO = 0.3f;
    private static final float CLAW_HALF = 0.12f;
    // 爪痕要落在目标身前，偏移不够会被目标模型挡掉一半
    private static final float CLAW_FORWARD_RATIO = 0.45f;

    private static final int SLASH_SEGMENTS = 8;
    private static final float SLASH_SECOND_DELAY = 0.14f;
    private static final float SLASH_SWEEP_RATIO = 0.26f;
    private static final float SLASH_HALF = 0.13f;
    private static final float SLASH_FORWARD_RATIO = 0.42f;

    private static final int LUNGE_SEGMENTS = 12;
    private static final float LUNGE_SWEEP_RATIO = 0.35f;
    private static final float LUNGE_HALF = 0.15f;
    private static final float LUNGE_DUST_RATIO = 0.55f;
    private static final float LUNGE_DUST_HALF = 0.2f;

    private static final double PARRY_FORWARD = 0.65;
    private static final float PARRY_RETICLE_RATIO = 0.8f;
    private static final double PARRY_LINE_HALF = 0.04;
    private static final int PARRY_SPARK_COUNT = 8;
    private static final float PARRY_SPARK_WINDOW = 0.32f;
    private static final float PARRY_SPARK_SIZE = 0.11f;

    private static final float BASH_SPAN = 2.27f;
    private static final int BASH_SEGMENTS = 24;
    private static final float BASH_PUSH_RATIO = 0.6f;
    // 抬离地面，防 z-fighting
    private static final float BASH_WALL_BOTTOM = 0.08f;
    // 比玩家高一头，墙要从视野中央横过去，见 drawShieldBash
    private static final float BASH_WALL_TOP = 2.3f;
    private static final int BASH_THRUST_COUNT = 3;
    private static final double BASH_THRUST_HALF = 0.09;
    private static final float BASH_THRUST_HEIGHT = 1.15f;

    private CombatArtExtraRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 放在实体查询和几何计算之前，放进循环里就只省了绘制，SharedEntityQuery 和遍历照付
        if (!VisualToggle.isEnabled(VisualEffectType.COMBAT_ART_EXTRA)) {
            return;
        }
        List<CombatArtEffectManager.CombatArtEffect> list = CombatArtEffectManager.getActive();
        if (list.isEmpty()) {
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

        Matrix4f matrix = VisualBatch.matrix();
        long now = System.currentTimeMillis();

        for (CombatArtEffectManager.CombatArtEffect fx : list) {
            if (!isHandled(fx.type)) {
                continue;
            }

            double dx = fx.x - cam.x;
            double dy = fx.y - cam.y;
            double dz = fx.z - cam.z;
            double distSqr = dx * dx + dy * dy + dz * dz;
            if (distSqr > CULL_SQR) {
                continue;
            }

            float p = CombatArtEffectManager.progressFor(fx, now);
            if (p <= 0.0005f || p >= 1f) {
                continue;
            }

            double visualRadius = Math.max(fx.radius, MIN_VISUAL_RADIUS);
            double edge = Math.max(0.0, Math.sqrt(distSqr) - visualRadius);
            float detail = VisualLod.detail(edge * edge);
            VisualLod.countInstance();

            float rx = (float) dx;
            float ryFoot = (float) dy;
            float rz = (float) dz;

            drawImpactFlash(builder, matrix, rx, ryFoot, rz, fx.radius, p);

            switch (fx.type) {
                case CombatArtEffectPacket.TYPE_INDOMITABLE ->
                        drawIndomitable(builder, matrix, rx, ryFoot, rz,
                                fx.radius, fx.baseAngle, p, detail);
                case CombatArtEffectPacket.TYPE_LION_CLAW ->
                        drawLionClaw(builder, matrix, rx, ryFoot, rz,
                                fx.radius, fx.baseAngle, p, detail);
                case CombatArtEffectPacket.TYPE_DOUBLE_SLASH ->
                        drawDoubleSlash(builder, matrix, rx, ryFoot, rz,
                                fx.radius, fx.baseAngle, p);
                case CombatArtEffectPacket.TYPE_LUNGE_UP ->
                        drawLungeUp(builder, matrix, rx, ryFoot, rz,
                                fx.radius, fx.baseAngle, p, detail);
                case CombatArtEffectPacket.TYPE_PARRY_WINDOW ->
                        drawParryWindow(builder, matrix, rx, ryFoot, rz,
                                fx.radius, fx.baseAngle, p, detail);
                case CombatArtEffectPacket.TYPE_SHIELD_BASH ->
                        drawShieldBash(builder, matrix, rx, ryFoot, rz,
                                fx.radius, fx.baseAngle, p, detail);
                default -> {
                    // isHandled 已经筛过，走不到这里；留着只是让 switch 完备
                }
            }
        }
    }

    // 单独拎出来，主循环在距离裁剪之前就能跳过别的渲染器的特效
    private static boolean isHandled(int type) {
        return type == CombatArtEffectPacket.TYPE_INDOMITABLE
                || type == CombatArtEffectPacket.TYPE_LION_CLAW
                || type == CombatArtEffectPacket.TYPE_DOUBLE_SLASH
                || type == CombatArtEffectPacket.TYPE_LUNGE_UP
                || type == CombatArtEffectPacket.TYPE_PARRY_WINDOW
                || type == CombatArtEffectPacket.TYPE_SHIELD_BASH;
    }

    // 可见性的最后保险，余光扫到亮度变化就够了，不参与 LOD 削减。
    // 三层同心菱形是为了中心过曝、边缘辉散，单层会读成一个几何贴片；用纯白，不干扰各演出自己的主色
    private static void drawImpactFlash(BufferBuilder b, Matrix4f m,
                                        float cx, float cyFoot, float cz,
                                        float radius, float p) {
        if (p >= FLASH_WINDOW) {
            return;
        }
        float k = 1f - p / FLASH_WINDOW;
        float intensity = k * k;
        if (intensity <= 0.01f) {
            return;
        }
        float y = cyFoot + CHEST_HEIGHT;
        float base = radius * FLASH_SIZE_RATIO;

        billboardDiamond(b, m, cx, y, cz, base * (0.7f + 0.8f * k),
                C_FLASH, FLASH_ALPHA * 0.3f * intensity);
        billboardDiamond(b, m, cx, y, cz, base * (0.4f + 0.5f * k),
                C_FLASH, FLASH_ALPHA * 0.6f * intensity);
        billboardDiamond(b, m, cx, y, cz, base * (0.18f + 0.22f * k),
                C_FLASH, FLASH_ALPHA * intensity);
    }

    private static void drawIndomitable(BufferBuilder b, Matrix4f m,
                                        float cx, float cyFoot, float cz,
                                        float radius, float baseAngle, float p, float detail) {
        float fade = 1f - smoothstep(0.5f, 1f, p);
        if (fade <= 0f) {
            return;
        }
        float chestY = cyFoot + CHEST_HEIGHT;

        if (VisualLod.keepLayer(detail, SHARD_KEEP_THRESHOLD)) {
            float push = easeOutCubic(clamp01(p / SHARD_PUSH_WINDOW));
            float dist = radius * (SHARD_START_RATIO + SHARD_PUSH_RATIO * push);
            float shardAlpha = 0.9f * fade * (1f - 0.5f * push);

            int drawn = VisualLod.scale(SHARD_COUNT, detail);
            int step = Math.max(1, SHARD_COUNT / drawn);
            for (int i = 0; i < SHARD_COUNT; i += step) {
                // 用原始条数算角度，削减后剩下的方位不变
                float a = baseAngle + TAU * i / SHARD_COUNT;
                float px = cx + Mth.cos(a) * dist;
                float pz = cz + Mth.sin(a) * dist;
                crossQuad(b, m, px, chestY - SHARD_HALF_HEIGHT, pz,
                        px, chestY + SHARD_HALF_HEIGHT, pz,
                        SHARD_HALF_WIDTH * 2.2f, C_STEEL_DEEP,
                        0.35f * shardAlpha, 0.12f * shardAlpha);
                crossQuad(b, m, px, chestY - SHARD_HALF_HEIGHT, pz,
                        px, chestY + SHARD_HALF_HEIGHT, pz,
                        SHARD_HALF_WIDTH, C_STEEL_GRAY,
                        shardAlpha, 0.4f * shardAlpha);
                crossQuad(b, m, px, chestY - SHARD_HALF_HEIGHT * 0.7f, pz,
                        px, chestY + SHARD_HALF_HEIGHT * 0.7f, pz,
                        SHARD_HALF_WIDTH * 0.35f, C_STEEL_WHITE,
                        shardAlpha, 0.5f * shardAlpha);
            }
        }

        float ringP = clamp01(p / 0.7f);
        if (ringP > 0f && ringP < 1f) {
            float rr = radius * easeOutCubic(ringP);
            float ringFade = (1f - ringP) * fade;
            int segments = VisualLod.scaleSegments(28, RING_SEGMENTS_MIN, detail);
            ring(b, m, cx, cyFoot + Y_OFFSET, cz, rr, segments, INDOMITABLE_RING_HALF,
                    C_STEEL_WHITE, 0.85f * ringFade);
            ring(b, m, cx, cyFoot + Y_OFFSET, cz, rr * 0.66f, segments,
                    INDOMITABLE_RING_HALF * 0.7f,
                    C_STEEL_DEEP, 0.5f * ringFade);
        }
    }

    private static void drawLionClaw(BufferBuilder b, Matrix4f m,
                                     float cx, float cyFoot, float cz,
                                     float radius, float baseAngle, float p, float detail) {
        float fade = 1f - smoothstep(0.4f, 1f, p);
        // 残影比主爪痕淡出得晚，这里不能按 fade 提前返回
        float ghostFade = 1f - smoothstep(0.6f, 1f, p);
        if (ghostFade <= 0f) {
            return;
        }

        float fwdX = Mth.cos(baseAngle);
        float fwdZ = Mth.sin(baseAngle);
        float ux = 0f, uy = 1f, uz = 0f;
        float wx = -fwdZ, wy = 0f, wz = fwdX;

        float ccx = cx - fwdX * radius * CLAW_FORWARD_RATIO;
        float ccy = cyFoot + CHEST_HEIGHT;
        float ccz = cz - fwdZ * radius * CLAW_FORWARD_RATIO;

        float su = radius * 0.78f, sv = radius * 0.6f;
        float eu = -radius * 0.68f, ev = -radius * 0.78f;
        float offU = radius * CLAW_GAP * 0.7f;
        float offV = -radius * CLAW_GAP * 0.7f;

        boolean drawGhost = VisualLod.keepLayer(detail, AFTERIMAGE_KEEP_THRESHOLD);

        for (int i = 0; i < CLAW_COUNT; i++) {
            float k = i - 1;
            float lenMul = (i == 1) ? 1f : 0.86f;
            float alphaMul = (i == 1) ? 1f : 0.82f;

            float sweep = easeOutCubic(clamp01((p - i * CLAW_STAGGER) / CLAW_SWEEP_RATIO));
            if (sweep <= 0f) {
                continue;
            }

            float u1 = su * lenMul + offU * k;
            float v1 = sv * lenMul + offV * k;
            float u2 = eu * lenMul + offU * k;
            float v2 = ev * lenMul + offV * k;

            if (drawGhost) {
                planeStroke(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                        u1, v1, u2, v2, CLAW_HALF * 1.9f, CLAW_SEGMENTS, sweep,
                        C_CLAW_DEEP, C_CLAW_DEEP, 0.45f * alphaMul * ghostFade);
            }

            planeStroke(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                    u1, v1, u2, v2, CLAW_HALF, CLAW_SEGMENTS, sweep,
                    C_CLAW_GOLD, C_CLAW_DEEP, 0.9f * alphaMul * fade);
            planeStroke(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                    u1, v1, u2, v2, CLAW_HALF * 0.38f, CLAW_SEGMENTS, sweep,
                    C_CLAW_WHITE, C_CLAW_GOLD, 1.0f * alphaMul * fade);
        }
    }

    // 两道都不削，只画一道就成了缩水的居合。
    // 第二道晚 SLASH_SECOND_DELAY，680ms 下约 95ms：再短看不出是两下，再长读成两次独立攻击
    private static void drawDoubleSlash(BufferBuilder b, Matrix4f m,
                                        float cx, float cyFoot, float cz,
                                        float radius, float baseAngle, float p) {
        float fade = 1f - smoothstep(0.45f, 1f, p);
        if (fade <= 0f) {
            return;
        }

        float fwdX = Mth.cos(baseAngle);
        float fwdZ = Mth.sin(baseAngle);
        float ux = 0f, uy = 1f, uz = 0f;
        float wx = -fwdZ, wy = 0f, wz = fwdX;

        float ccx = cx - fwdX * radius * SLASH_FORWARD_RATIO;
        float ccy = cyFoot + CHEST_HEIGHT;
        float ccz = cz - fwdZ * radius * SLASH_FORWARD_RATIO;

        float d = radius * 0.8f;

        float sweep1 = easeOutCubic(clamp01(p / SLASH_SWEEP_RATIO));
        if (sweep1 > 0f) {
            planeStroke(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                    -d, d, d, -d, SLASH_HALF, SLASH_SEGMENTS, sweep1,
                    C_SLASH_STEEL, C_SLASH_SHADOW, 0.88f * fade);
            planeStroke(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                    -d, d, d, -d, SLASH_HALF * 0.34f, SLASH_SEGMENTS, sweep1,
                    C_SLASH_EDGE, C_SLASH_STEEL, 1.0f * fade);
        }

        float sweep2 = easeOutCubic(clamp01((p - SLASH_SECOND_DELAY) / SLASH_SWEEP_RATIO));
        if (sweep2 > 0f) {
            planeStroke(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                    d, d, -d, -d, SLASH_HALF, SLASH_SEGMENTS, sweep2,
                    C_SLASH_STEEL, C_SLASH_SHADOW, 0.88f * fade);
            planeStroke(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                    d, d, -d, -d, SLASH_HALF * 0.34f, SLASH_SEGMENTS, sweep2,
                    C_SLASH_EDGE, C_SLASH_STEEL, 1.0f * fade);
        }
    }

    private static void drawLungeUp(BufferBuilder b, Matrix4f m,
                                    float cx, float cyFoot, float cz,
                                    float radius, float baseAngle, float p, float detail) {
        float fade = 1f - smoothstep(0.5f, 1f, p);
        if (fade <= 0f) {
            return;
        }

        float fwdX = Mth.cos(baseAngle);
        float fwdZ = Mth.sin(baseAngle);
        float ux = 0f, uy = 1f, uz = 0f;
        float wx = -fwdZ, wy = 0f, wz = fwdX;

        float dustP = clamp01(p / LUNGE_DUST_RATIO);
        if (dustP > 0f && dustP < 1f) {
            float rr = radius * easeOutCubic(dustP);
            float dustFade = (1f - dustP) * fade;
            int segments = VisualLod.scaleSegments(28, RING_SEGMENTS_MIN, detail);
            ring(b, m, cx, cyFoot + Y_OFFSET, cz, rr, segments, LUNGE_DUST_HALF,
                    C_LUNGE_DUST, 0.6f * dustFade);
            ring(b, m, cx, cyFoot + Y_OFFSET, cz, rr * 1.18f, segments,
                    LUNGE_DUST_HALF * 0.7f,
                    C_LUNGE_DEEP, 0.34f * dustFade);
        }

        float sweep = easeOutCubic(clamp01(p / LUNGE_SWEEP_RATIO));
        if (sweep <= 0f) {
            return;
        }
        float ccx = cx;
        float ccy = cyFoot;
        float ccz = cz;

        int drawn = Math.max(1, Math.round(LUNGE_SEGMENTS * sweep));
        float prevU = arcU(0f, radius);
        float prevV = arcV(0f, radius);
        for (int i = 1; i <= drawn; i++) {
            float t = (float) i / LUNGE_SEGMENTS;
            float u = arcU(t, radius);
            float v = arcV(t, radius);
            float hw = LUNGE_HALF * Mth.sin((float) Math.PI * t);
            float aPrev = fade * (float) Math.pow((i - 1) / (float) LUNGE_SEGMENTS, 1.2);
            float aCur = fade * (float) Math.pow(t, 1.2);
            planeLine(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                    prevU, prevV, u, v, hw * 2.4f, C_LUNGE_DUST,
                    0.35f * aPrev, 0.35f * aCur);
            planeLine(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                    prevU, prevV, u, v, hw, C_LUNGE_EDGE, aPrev, aCur);
            prevU = u;
            prevV = v;
        }

        if (sweep > 0.82f) {
            float k = (sweep - 0.82f) / 0.18f;
            float tipU = arcU(1f, radius);
            float tipV = arcV(1f, radius);
            float tx = ccx + wx * tipU + ux * tipV;
            float ty = ccy + wy * tipU + uy * tipV;
            float tz = ccz + wz * tipU + uz * tipV;
            billboardDiamond(b, m, tx, ty, tz,
                    radius * 0.22f * (0.6f + 0.6f * k), C_LUNGE_DUST, 0.5f * k * fade);
            billboardDiamond(b, m, tx, ty, tz,
                    radius * 0.12f * (0.6f + 0.6f * k), C_LUNGE_EDGE, 0.95f * k * fade);
        }
    }

    // 带一点弧度：直线读起来像戳，不像挑
    private static float arcU(float t, float radius) {
        return radius * (0.3f - 0.55f * t);
    }

    private static float arcV(float t, float radius) {
        return radius * (-0.25f + 1.35f * t);
    }

    // 这是状态提示不是打击反馈，要贯穿整个反击窗口；尺度要克制，不能挡住正要反击的目标。
    // 准星收缩就是倒计时，时长要和附魔的 10 刻反击窗口对齐，见 CombatArtEffectManager.PARRY_WINDOW_DURATION_MS
    private static void drawParryWindow(BufferBuilder b, Matrix4f m,
                                        float cx, float cyFoot, float cz,
                                        float radius, float baseAngle, float p, float detail) {
        float fade = 1f - smoothstep(0.8f, 1f, p);
        if (fade <= 0f) {
            return;
        }

        float fwdX = Mth.cos(baseAngle);
        float fwdZ = Mth.sin(baseAngle);
        float ux = 0f, uy = 1f, uz = 0f;
        float wx = -fwdZ, wy = 0f, wz = fwdX;

        float ccx = cx + fwdX * (float) PARRY_FORWARD;
        float ccy = cyFoot + CHEST_HEIGHT;
        float ccz = cz + fwdZ * (float) PARRY_FORWARD;

        float reticle = radius * PARRY_RETICLE_RATIO * (1f - p * 0.72f);
        if (reticle > 0.05f) {
            int segments = VisualLod.scaleSegments(24, PLANE_RING_SEGMENTS_MIN, detail);
            double half = PARRY_LINE_HALF;
            planeRing(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                    reticle - half * 2.0, reticle + half * 2.0, segments, 0f,
                    C_PARRY_DEEP, 0.45f * fade, 0.45f * fade);
            planeRing(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                    reticle - half, reticle + half, segments, 0f,
                    C_PARRY_GOLD, 0.95f * fade, 0.95f * fade);
            float inner = reticle * 0.35f;
            float outer = reticle * 0.8f;
            planeLine(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                    inner, 0f, outer, 0f, half, C_PARRY_SPARK, 0.95f * fade, 0.45f * fade);
            planeLine(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                    -inner, 0f, -outer, 0f, half, C_PARRY_SPARK, 0.95f * fade, 0.45f * fade);
            planeLine(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                    0f, inner, 0f, outer, half, C_PARRY_SPARK, 0.95f * fade, 0.45f * fade);
            planeLine(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                    0f, -inner, 0f, -outer, half, C_PARRY_SPARK, 0.95f * fade, 0.45f * fade);
        }

        if (p < PARRY_SPARK_WINDOW) {
            float k = p / PARRY_SPARK_WINDOW;
            float flash = 1f - k;

            int segments = VisualLod.scaleSegments(24, PLANE_RING_SEGMENTS_MIN, detail);
            float burst = radius * (0.4f + 0.95f * easeOutCubic(k));
            planeRing(b, m, ccx, ccy, ccz, ux, uy, uz, wx, wy, wz,
                    burst - 0.055, burst + 0.055, segments, 0f,
                    C_PARRY_SPARK, 0.9f * flash, 0.9f * flash);

            // 按步长抽取，截断会让火星只朝一侧飞
            if (VisualLod.keepLayer(detail, SPARK_KEEP_THRESHOLD)) {
                int drawn = VisualLod.scale(PARRY_SPARK_COUNT, detail);
                int step = Math.max(1, PARRY_SPARK_COUNT / drawn);
                float dist = radius * (0.3f + 1.2f * easeOutCubic(k));
                for (int i = 0; i < PARRY_SPARK_COUNT; i += step) {
                    // 用原始数量算角度，削减后剩下的方位不变
                    float a = TAU * i / PARRY_SPARK_COUNT + baseAngle * 0.3f;
                    float su = Mth.cos(a) * dist;
                    float sv = Mth.sin(a) * dist;
                    float sx = ccx + wx * su + ux * sv;
                    float sy = ccy + wy * su + uy * sv;
                    float sz = ccz + wz * su + uz * sv;
                    billboardDiamond(b, m, sx, sy, sz,
                            PARRY_SPARK_SIZE * (0.5f + 0.8f * flash),
                            C_PARRY_DEEP, 0.9f * flash);
                    billboardDiamond(b, m, sx, sy, sz,
                            PARRY_SPARK_SIZE * 0.5f * (0.5f + 0.8f * flash),
                            C_PARRY_SPARK, 0.98f * flash);
                }
            }
        }
    }

    // 主体是竖起来的扇面墙，不画在地上：举盾时视线平视，脚下几格的水平面正好在死角，挨打时视角还在晃。
    // 画扇形不画整圈：附魔的击退只作用于正面的攻击者，整圈会让人以为身后的也被推开了
    private static void drawShieldBash(BufferBuilder b, Matrix4f m,
                                       float cx, float cyFoot, float cz,
                                       float radius, float baseAngle, float p, float detail) {
        float fade = 1f - smoothstep(0.4f, 1f, p);
        if (fade <= 0f) {
            return;
        }
        float push = easeOutCubic(clamp01(p / BASH_PUSH_RATIO));
        int segments = VisualLod.scaleSegments(BASH_SEGMENTS, RING_SEGMENTS_MIN, detail);
        float startAngle = baseAngle - BASH_SPAN * 0.5f;

        double rOuter = radius * (0.25 + 0.85 * push);
        if (rOuter <= 0.05) {
            return;
        }

        float wallBottom = cyFoot + BASH_WALL_BOTTOM;
        float wallTop = cyFoot + BASH_WALL_TOP;
        wall(b, m, cx, cyFoot, cz, (float) (rOuter * 1.06), startAngle, BASH_SPAN,
                segments, wallBottom, wallTop, C_BASH_GRAY,
                0.42f * fade, 0.06f * fade);
        wall(b, m, cx, cyFoot, cz, (float) rOuter, startAngle, BASH_SPAN,
                segments, wallBottom, wallTop, C_BASH_WHITE,
                0.72f * fade, 0.1f * fade);

        float y = cyFoot + Y_OFFSET;
        double rInner = rOuter * 0.55;
        band(b, m, cx, cz, y, rInner, rOuter, startAngle, BASH_SPAN, segments,
                C_BASH_WHITE, 0.55f * fade, 0.08f * fade);
        band(b, m, cx, cz, y, rOuter, rOuter * 1.26, startAngle, BASH_SPAN, segments,
                C_BASH_GRAY, 0.3f * fade, 0f);

        if (VisualLod.keepLayer(detail, THRUST_KEEP_THRESHOLD)) {
            float thrustP = clamp01(p / 0.45f);
            float thrustFade = (1f - thrustP) * fade;
            if (thrustFade > 0.01f) {
                float ty = cyFoot + BASH_THRUST_HEIGHT;
                double near = radius * 0.3;
                double far = radius * (0.5 + 0.8 * easeOutCubic(thrustP));
                for (int i = 0; i < BASH_THRUST_COUNT; i++) {
                    float a = baseAngle + (i - 1) * (BASH_SPAN * 0.28f);
                    float ca = Mth.cos(a);
                    float sa = Mth.sin(a);
                    line(b, m, cx + ca * (float) near, cz + sa * (float) near,
                            cx + ca * (float) far, cz + sa * (float) far, ty,
                            BASH_THRUST_HALF, C_BASH_DEEP, 0.8f * thrustFade, 0f);
                }
            }
        }
    }

    // 平面坐标 (pu, pv) 映射到世界：P = center + w·pu + u·pv，u 是世界上方，w 是持有者正右方

    private static void planeStroke(BufferBuilder b, Matrix4f m,
                                    float cx, float cy, float cz,
                                    float ux, float uy, float uz,
                                    float wx, float wy, float wz,
                                    float u1, float v1, float u2, float v2,
                                    float maxHalf, int segments, float sweep,
                                    float[] colHead, float[] colTail, float alpha) {
        if (sweep <= 0f || alpha <= 0.004f) {
            return;
        }
        int drawn = Math.max(1, Math.round(segments * sweep));
        float prevU = u1;
        float prevV = v1;
        for (int i = 1; i <= drawn; i++) {
            // t 按完整笔画算，不按已画出的部分，宽度包络和颜色才不会随 sweep 伸缩
            float t = (float) i / segments;
            float u = u1 + (u2 - u1) * t;
            float v = v1 + (v2 - v1) * t;
            float hw = maxHalf * Mth.sin((float) Math.PI * t);
            float tPrev = (float) (i - 1) / segments;
            float aPrev = alpha * (float) Math.pow(tPrev, 1.2);
            float aCur = alpha * (float) Math.pow(t, 1.2);
            float[] col = (t < 0.5f) ? colHead : colTail;
            planeLine(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz,
                    prevU, prevV, u, v, hw, col, aPrev, aCur);
            prevU = u;
            prevV = v;
        }
    }

    private static void planeLine(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float ux, float uy, float uz,
                                  float wx, float wy, float wz,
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
        double a1u = px1 + nx, a1w = py1 + ny;
        double a2u = px1 - nx, a2w = py1 - ny;
        double b1u = px2 + nx, b1w = py2 + ny;
        double b2u = px2 - nx, b2w = py2 - ny;

        float ax1 = cx + wx * (float) a1u + ux * (float) a1w;
        float ay1 = cy + wy * (float) a1u + uy * (float) a1w;
        float az1 = cz + wz * (float) a1u + uz * (float) a1w;
        float ax2 = cx + wx * (float) a2u + ux * (float) a2w;
        float ay2 = cy + wy * (float) a2u + uy * (float) a2w;
        float az2 = cz + wz * (float) a2u + uz * (float) a2w;
        float bx1 = cx + wx * (float) b1u + ux * (float) b1w;
        float by1 = cy + wy * (float) b1u + uy * (float) b1w;
        float bz1 = cz + wz * (float) b1u + uz * (float) b1w;
        float bx2 = cx + wx * (float) b2u + ux * (float) b2w;
        float by2 = cy + wy * (float) b2u + uy * (float) b2w;
        float bz2 = cz + wz * (float) b2u + uz * (float) b2w;

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx1, by1, bz1).color(r, g, bl, a2).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();
        b.vertex(m, ax2, ay2, az2).color(r, g, bl, a1).endVertex();
    }

    private static void planeRing(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float ux, float uy, float uz,
                                  float wx, float wy, float wz,
                                  double rInner, double rOuter, int segments, float rot,
                                  float[] col, float alphaInner, float alphaOuter) {
        if (rOuter <= rInner || segments < 3) {
            return;
        }
        if (alphaInner <= 0.004f && alphaOuter <= 0.004f) {
            return;
        }
        if (rInner < 0.0) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float ri = (float) rInner, ro = (float) rOuter;
        float prevCos = Mth.cos(rot);
        float prevSin = Mth.sin(rot);
        for (int i = 1; i <= segments; i++) {
            float a = rot + TAU * i / segments;
            float ca = Mth.cos(a);
            float sa = Mth.sin(a);

            float ox0 = cx + (wx * prevCos + ux * prevSin) * ro;
            float oy0 = cy + (wy * prevCos + uy * prevSin) * ro;
            float oz0 = cz + (wz * prevCos + uz * prevSin) * ro;
            float ox1 = cx + (wx * ca + ux * sa) * ro;
            float oy1 = cy + (wy * ca + uy * sa) * ro;
            float oz1 = cz + (wz * ca + uz * sa) * ro;
            float ix0 = cx + (wx * prevCos + ux * prevSin) * ri;
            float iy0 = cy + (wy * prevCos + uy * prevSin) * ri;
            float iz0 = cz + (wz * prevCos + uz * prevSin) * ri;
            float ix1 = cx + (wx * ca + ux * sa) * ri;
            float iy1 = cy + (wy * ca + uy * sa) * ri;
            float iz1 = cz + (wz * ca + uz * sa) * ri;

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

    // 不做双面：顶点色渲染不剔背面，单层两侧都看得见
    private static void wall(BufferBuilder b, Matrix4f m,
                             float cx, float cyFoot, float cz, float radius,
                             float startAngle, float span, int segments,
                             float yBottom, float yTop,
                             float[] col, float alphaBottom, float alphaTop) {
        if (radius <= 1.0e-4f || segments < 2) {
            return;
        }
        if (alphaBottom <= 0.004f && alphaTop <= 0.004f) {
            return;
        }
        if (yTop <= yBottom) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        for (int i = 0; i < segments; i++) {
            float a0 = startAngle + span * i / segments;
            float a1 = startAngle + span * (i + 1) / segments;
            float x0 = cx + radius * Mth.cos(a0);
            float z0 = cz + radius * Mth.sin(a0);
            float x1 = cx + radius * Mth.cos(a1);
            float z1 = cz + radius * Mth.sin(a1);

            float edge0 = Mth.sin((float) Math.PI * i / segments);
            float edge1 = Mth.sin((float) Math.PI * (i + 1) / segments);
            // 下限 0.35：完全渐隐的话墙两端像缺了角，看着像渲染出错
            float e0 = 0.35f + 0.65f * edge0;
            float e1 = 0.35f + 0.65f * edge1;

            b.vertex(m, x0, yBottom, z0).color(r, g, bl, alphaBottom * e0).endVertex();
            b.vertex(m, x1, yBottom, z1).color(r, g, bl, alphaBottom * e1).endVertex();
            b.vertex(m, x1, yTop, z1).color(r, g, bl, alphaTop * e1).endVertex();

            b.vertex(m, x0, yBottom, z0).color(r, g, bl, alphaBottom * e0).endVertex();
            b.vertex(m, x1, yTop, z1).color(r, g, bl, alphaTop * e1).endVertex();
            b.vertex(m, x0, yTop, z0).color(r, g, bl, alphaTop * e0).endVertex();
        }
    }

    private static void ring(BufferBuilder b, Matrix4f m,
                             float cx, float cy, float cz, float radius, int segments,
                             float halfWidth, float[] col, float alpha) {
        if (alpha <= 0.004f || radius <= 1.0e-4f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float rInner = Math.max(0f, radius - halfWidth);
        float rOuter = radius + halfWidth;
        for (int i = 0; i < segments; i++) {
            double a0 = (TAU * i) / segments;
            double a1 = (TAU * (i + 1)) / segments;
            float ox0 = cx + rOuter * (float) Math.cos(a0);
            float oz0 = cz + rOuter * (float) Math.sin(a0);
            float ox1 = cx + rOuter * (float) Math.cos(a1);
            float oz1 = cz + rOuter * (float) Math.sin(a1);
            float ix0 = cx + rInner * (float) Math.cos(a0);
            float iz0 = cz + rInner * (float) Math.sin(a0);
            float ix1 = cx + rInner * (float) Math.cos(a1);
            float iz1 = cz + rInner * (float) Math.sin(a1);

            b.vertex(m, ox0, cy, oz0).color(r, g, bl, alpha).endVertex();
            b.vertex(m, ox1, cy, oz1).color(r, g, bl, alpha).endVertex();
            b.vertex(m, ix1, cy, iz1).color(r, g, bl, alpha).endVertex();

            b.vertex(m, ox0, cy, oz0).color(r, g, bl, alpha).endVertex();
            b.vertex(m, ix1, cy, iz1).color(r, g, bl, alpha).endVertex();
            b.vertex(m, ix0, cy, iz0).color(r, g, bl, alpha).endVertex();
        }
    }

    private static void band(BufferBuilder b, Matrix4f m, float cx, float cz, float cy,
                             double rInner, double rOuter, float startAngle, float span,
                             int segments, float[] col, float alphaInner, float alphaOuter) {
        if (alphaInner <= 0.004f && alphaOuter <= 0.004f) {
            return;
        }
        if (rOuter <= rInner) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        for (int i = 0; i < segments; i++) {
            double a0 = startAngle + span * i / segments;
            double a1 = startAngle + span * (i + 1) / segments;
            float cos0 = (float) Math.cos(a0), sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1), sin1 = (float) Math.sin(a1);

            float ox0 = (float) (cx + rOuter * cos0), oz0 = (float) (cz + rOuter * sin0);
            float ox1 = (float) (cx + rOuter * cos1), oz1 = (float) (cz + rOuter * sin1);
            float ix0 = (float) (cx + rInner * cos0), iz0 = (float) (cz + rInner * sin0);
            float ix1 = (float) (cx + rInner * cos1), iz1 = (float) (cz + rInner * sin1);

            b.vertex(m, ox0, cy, oz0).color(r, g, bl, alphaOuter).endVertex();
            b.vertex(m, ox1, cy, oz1).color(r, g, bl, alphaOuter).endVertex();
            b.vertex(m, ix1, cy, iz1).color(r, g, bl, alphaInner).endVertex();

            b.vertex(m, ox0, cy, oz0).color(r, g, bl, alphaOuter).endVertex();
            b.vertex(m, ix1, cy, iz1).color(r, g, bl, alphaInner).endVertex();
            b.vertex(m, ix0, cy, iz0).color(r, g, bl, alphaInner).endVertex();
        }
    }

    private static void line(BufferBuilder b, Matrix4f m,
                             float x1, float z1, float x2, float z2, float y,
                             double hw, float[] col, float a1, float a2) {
        if (a1 <= 0.004f && a2 <= 0.004f) {
            return;
        }
        double dx = x2 - x1, dz = z2 - z1;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0e-6) {
            return;
        }
        double nx = -dz / len * hw;
        double nz = dx / len * hw;
        float r = col[0], g = col[1], bl = col[2];
        float ax1 = (float) (x1 + nx), az1 = (float) (z1 + nz);
        float ax2 = (float) (x1 - nx), az2 = (float) (z1 - nz);
        float bx1 = (float) (x2 + nx), bz1 = (float) (z2 + nz);
        float bx2 = (float) (x2 - nx), bz2 = (float) (z2 - nz);

        b.vertex(m, ax1, y, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx1, y, bz1).color(r, g, bl, a2).endVertex();
        b.vertex(m, bx2, y, bz2).color(r, g, bl, a2).endVertex();

        b.vertex(m, ax1, y, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx2, y, bz2).color(r, g, bl, a2).endVertex();
        b.vertex(m, ax2, y, az2).color(r, g, bl, a1).endVertex();
    }

    // 不做 billboard：碎片朝各个方向推开，billboard 会全部正对相机，看不出四散
    private static void crossQuad(BufferBuilder b, Matrix4f m,
                                  float x1, float y1, float z1,
                                  float x2, float y2, float z2,
                                  float hw, float[] col, float a1, float a2) {
        if (a1 <= 0.004f && a2 <= 0.004f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        worldQuad(b, m, x1 - hw, y1, z1, x1 + hw, y1, z1,
                x2 + hw, y2, z2, x2 - hw, y2, z2, r, g, bl, a1, a2);
        worldQuad(b, m, x1, y1, z1 - hw, x1, y1, z1 + hw,
                x2, y2, z2 + hw, x2, y2, z2 - hw, r, g, bl, a1, a2);
    }

    private static void worldQuad(BufferBuilder b, Matrix4f m,
                                  float ax, float ay, float az, float bx, float by, float bz,
                                  float cx, float cy, float cz, float dx, float dy, float dz,
                                  float r, float g, float bl, float aAB, float aCD) {
        b.vertex(m, ax, ay, az).color(r, g, bl, aAB).endVertex();
        b.vertex(m, bx, by, bz).color(r, g, bl, aAB).endVertex();
        b.vertex(m, cx, cy, cz).color(r, g, bl, aCD).endVertex();

        b.vertex(m, ax, ay, az).color(r, g, bl, aAB).endVertex();
        b.vertex(m, cx, cy, cz).color(r, g, bl, aCD).endVertex();
        b.vertex(m, dx, dy, dz).color(r, g, bl, aCD).endVertex();
    }

    private static void billboardDiamond(BufferBuilder b, Matrix4f m,
                                         float cx, float cy, float cz, float size,
                                         float[] col, float alpha) {
        if (alpha <= 0.004f || size <= 1.0e-4f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float rx = VisualBatch.rightX() * size;
        float ry = VisualBatch.rightY() * size;
        float rz = VisualBatch.rightZ() * size;
        float upx = VisualBatch.upX() * size;
        float upy = VisualBatch.upY() * size;
        float upz = VisualBatch.upZ() * size;

        float p0x = cx + upx, p0y = cy + upy, p0z = cz + upz;
        float p1x = cx + rx, p1y = cy + ry, p1z = cz + rz;
        float p2x = cx - upx, p2y = cy - upy, p2z = cz - upz;
        float p3x = cx - rx, p3y = cy - ry, p3z = cz - rz;

        diamondTri(b, m, cx, cy, cz, p0x, p0y, p0z, p1x, p1y, p1z, r, g, bl, alpha);
        diamondTri(b, m, cx, cy, cz, p1x, p1y, p1z, p2x, p2y, p2z, r, g, bl, alpha);
        diamondTri(b, m, cx, cy, cz, p2x, p2y, p2z, p3x, p3y, p3z, r, g, bl, alpha);
        diamondTri(b, m, cx, cy, cz, p3x, p3y, p3z, p0x, p0y, p0z, r, g, bl, alpha);
    }

    private static void diamondTri(BufferBuilder b, Matrix4f m,
                                   float cx, float cy, float cz,
                                   float ax, float ay, float az,
                                   float bx, float by, float bz,
                                   float r, float g, float bl, float alpha) {
        b.vertex(m, cx, cy, cz).color(r, g, bl, alpha).endVertex();
        b.vertex(m, ax, ay, az).color(r, g, bl, 0f).endVertex();
        b.vertex(m, bx, by, bz).color(r, g, bl, 0f).endVertex();
    }

    private static float easeOutCubic(float t) {
        float inv = 1f - t;
        return 1f - inv * inv * inv;
    }

    private static float smoothstep(float e0, float e1, float x) {
        if (e1 <= e0) {
            return x < e0 ? 0f : 1f;
        }
        float t = clamp01((x - e0) / (e1 - e0));
        return t * t * (3f - 2f * t);
    }

    private static float clamp01(float v) {
        if (v < 0f) {
            return 0f;
        }
        return Math.min(v, 1f);
    }
}
