package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.client.RenderLevelStageEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.joml.Matrix4f;
import pers.roinflam.carianstyle.network.CombatArtEffectPacket;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 三套演出都是高频主动技，团战同屏并发比死亡演出密得多，所以要接 VisualLod；FULL_DETAIL_RANGE 内系数恒为 1。
// 金光丝按步长抽取不截断，否则只朝一侧升；刀尖火花、地面切割线、十字圣徽顶点少又是唯一的表达，不削
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class CombatArtEffectRenderer {

    // 防 z-fighting
    private static final float Y_OFFSET = 0.02f;
    private static final double CULL = 64.0;
    private static final float TAU = (float) (Math.PI * 2.0);

    // 12 段每段 12.5°，4 格半径下离真弧约 2.4cm；再少扫过时会显出折线
    private static final int IAI_ARC_SEGMENTS_MIN = 12;

    // 整圈 20 段每段 18°，3 格半径下离真弧约 3.7cm
    private static final int SPIN_ARC_SEGMENTS_MIN = 20;

    // 分段只用来沿高度做透明度渐变，1 段整根就成了均匀不透明
    private static final int PRAYER_COLUMN_SEGMENTS_MIN = 3;

    private static final int RING_SEGMENTS_MIN = 16;

    private static final float IAI_AFTERIMAGE_KEEP_THRESHOLD = 0.55f;

    private static final float PRAYER_THREAD_KEEP_THRESHOLD = 0.45f;

    // 祈祷的体量在 14 格高的光柱上，不在地面金环；按柱高 0.4 倍（约 5.6 格）算边界，站在柱脚仰头看时才不会被当成远处削掉
    private static final double PRAYER_VISUAL_RADIUS_FACTOR = 0.4;

    private static final int IAI_EDGE = 0xFFFFFF;
    private static final int IAI_STEEL = 0xC2D0E4;
    private static final int IAI_SHADOW = 0x6B84AE;

    private static final int SPIN_EDGE = 0xFFF4E4;
    private static final int SPIN_AMBER = 0xFFB347;
    private static final int SPIN_DUST = 0xB08048;

    private static final int PRAYER_CORE = 0xFFF8E0;
    private static final int PRAYER_GOLD = 0xFFD98A;
    private static final int PRAYER_DEEP = 0xC9962F;

    // C_ 开头的是类加载时解包一次、一直复用的颜色数组，只读：传给 VisualColor.*Into 当 dst 会把这个配色永久改掉

    private static final float[] C_IAI_EDGE = VisualColor.constant(IAI_EDGE);
    private static final float[] C_IAI_STEEL = VisualColor.constant(IAI_STEEL);
    private static final float[] C_IAI_SHADOW = VisualColor.constant(IAI_SHADOW);
    private static final float[] C_SPIN_EDGE = VisualColor.constant(SPIN_EDGE);
    private static final float[] C_SPIN_AMBER = VisualColor.constant(SPIN_AMBER);
    private static final float[] C_SPIN_DUST = VisualColor.constant(SPIN_DUST);
    private static final float[] C_PRAYER_CORE = VisualColor.constant(PRAYER_CORE);
    private static final float[] C_PRAYER_GOLD = VisualColor.constant(PRAYER_GOLD);
    private static final float[] C_PRAYER_DEEP = VisualColor.constant(PRAYER_DEEP);

    private static final float IAI_SWEEP_SPAN = 2.62f;
    private static final float IAI_SWEEP_RATIO = 0.25f;
    private static final int IAI_ARC_SEGMENTS = 36;
    private static final int IAI_AFTERIMAGE_COUNT = 2;

    private static final float SPIN_SWEEP_RATIO = 0.6f;
    private static final int SPIN_ARC_SEGMENTS = 64;
    private static final float SPIN_TRAIL_SPAN = 3.5f;

    private static final float PRAYER_COLUMN_HEIGHT = 14.0f;
    private static final int PRAYER_COLUMN_SEGMENTS = 10;
    private static final float PRAYER_COLUMN_HALF = 0.55f;
    private static final int PRAYER_THREAD_COUNT = 8;

    private CombatArtEffectRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 放在实体查询和几何计算之前，放进循环里就只省了绘制，SharedEntityQuery 和遍历照付
        if (!VisualToggle.isEnabled(VisualEffectType.COMBAT_ART_EFFECT)) {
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
        double cullSqr = CULL * CULL;

        for (CombatArtEffectManager.CombatArtEffect fx : list) {
            double dx = fx.x - cam.x;
            double dy = fx.y - cam.y;
            double dz = fx.z - cam.z;
            double distSqr = dx * dx + dy * dy + dz * dz;
            if (distSqr > cullSqr) {
                continue;
            }

            float p = CombatArtEffectManager.progressFor(fx, now);
            if (p <= 0.0005f || p >= 1f) {
                continue;
            }

            float detail = detailFor(fx.type, distSqr, fx.radius);
            // 不登记的话全局 crowdFactor 会被低估，别的渲染器削得不够
            VisualLod.countInstance();

            float rx = (float) dx;
            float ry = (float) dy + Y_OFFSET;
            float rz = (float) dz;

            switch (fx.type) {
                case CombatArtEffectPacket.TYPE_IAI_SLASH ->
                        drawIaiSlash(builder, matrix, rx, ry, rz, fx.radius, fx.baseAngle, p, detail);
                case CombatArtEffectPacket.TYPE_SPIN_SLASH ->
                        drawSpinSlash(builder, matrix, rx, ry, rz, fx.radius, fx.baseAngle, p, detail);
                case CombatArtEffectPacket.TYPE_PRAYER_STRIKE ->
                        drawPrayerStrike(builder, matrix, rx, ry, rz, fx.radius, fx.baseAngle, p, detail);
                default -> {
                    // 不画通用回退，画个不相干的圈反而误导
                }
            }
        }
    }

    private static float detailFor(int type, double distSqr, double radius) {
        double visualRadius = visualRadiusFor(type, radius);
        double edge = Math.max(0.0, Math.sqrt(distSqr) - visualRadius);
        return VisualLod.detail(edge * edge);
    }

    private static double visualRadiusFor(int type, double radius) {
        if (type == CombatArtEffectPacket.TYPE_PRAYER_STRIKE) {
            return Math.max(radius, PRAYER_COLUMN_HEIGHT * PRAYER_VISUAL_RADIUS_FACTOR);
        }
        return radius;
    }

    private static void drawIaiSlash(BufferBuilder b, Matrix4f m,
                                     float cx, float cy, float cz,
                                     float radius, float baseAngle, float p, float detail) {
        float sweep = easeOutCubic(clamp01(p / IAI_SWEEP_RATIO));
        float fade = 1f - smoothstep(IAI_SWEEP_RATIO, 1f, p);
        if (fade <= 0f || sweep <= 0f) {
            return;
        }

        final float[] edge = C_IAI_EDGE;
        final float[] steel = C_IAI_STEEL;
        final float[] shadow = C_IAI_SHADOW;

        float startAngle = baseAngle - IAI_SWEEP_SPAN * 0.5f;

        float slashY = cy + 1.0f;

        int arcSegments = VisualLod.scaleSegments(IAI_ARC_SEGMENTS, IAI_ARC_SEGMENTS_MIN, detail);

        drawSlashArc(b, m, cx, slashY, cz, radius * 1.02f, radius * 1.18f,
                startAngle, IAI_SWEEP_SPAN, sweep, arcSegments, shadow, 0.30f * fade);
        drawSlashArc(b, m, cx, slashY, cz, radius * 0.86f, radius * 1.04f,
                startAngle, IAI_SWEEP_SPAN, sweep, arcSegments, steel, 0.72f * fade);
        drawSlashArc(b, m, cx, slashY, cz, radius * 0.95f, radius * 1.00f,
                startAngle, IAI_SWEEP_SPAN, sweep, arcSegments, edge, 1.00f * fade);

        if (VisualLod.keepLayer(detail, IAI_AFTERIMAGE_KEEP_THRESHOLD)) {
            for (int i = 1; i <= IAI_AFTERIMAGE_COUNT; i++) {
                float lag = i * 0.16f;
                float ghostSweep = easeOutCubic(clamp01((p - lag * IAI_SWEEP_RATIO) / IAI_SWEEP_RATIO));
                if (ghostSweep <= 0f) {
                    continue;
                }
                float shrink = 1f - i * 0.14f;
                float ghostAlpha = 0.34f / i * fade;
                drawSlashArc(b, m, cx, slashY - i * 0.12f, cz,
                        radius * 0.88f * shrink, radius * 0.98f * shrink,
                        startAngle, IAI_SWEEP_SPAN, ghostSweep, arcSegments, steel, ghostAlpha);
            }
        }

        if (p < 0.12f) {
            float flash = 1f - p / 0.12f;
            float fx = cx + (float) Math.cos(startAngle) * radius * 0.75f;
            float fz = cz + (float) Math.sin(startAngle) * radius * 0.75f;
            crossQuad(b, m, fx, cy + 0.15f, fz, fx, cy + 2.3f, fz,
                    0.10f, edge, 0.95f * flash, 0.15f * flash);
            crossQuad(b, m, fx, cy + 0.15f, fz, fx, cy + 2.3f, fz,
                    0.26f, steel, 0.45f * flash, 0.05f * flash);
        }

        float crackGrow = easeOutCubic(clamp01(p / 0.30f));
        float crackFade = 1f - smoothstep(0.35f, 0.85f, p);
        if (crackFade > 0f) {
            double fwdX = Math.cos(baseAngle);
            double fwdZ = Math.sin(baseAngle);
            float len = radius * 1.5f * crackGrow;
            line(b, m,
                    cx + (float) fwdX * radius * 0.2f, cz + (float) fwdZ * radius * 0.2f,
                    cx + (float) fwdX * len, cz + (float) fwdZ * len,
                    cy, 0.05f, edge, 0.75f * crackFade, 0f);
        }

        if (sweep < 1f) {
            float frontAngle = startAngle + IAI_SWEEP_SPAN * sweep;
            float fx = cx + (float) Math.cos(frontAngle) * radius;
            float fz = cz + (float) Math.sin(frontAngle) * radius;
            spark(b, m, fx, fz, slashY, radius * 0.10f + 0.10f, edge, 0.9f * fade);
        }
    }

    // 匀速扫不用缓出：附魔里玩家是匀速转 12 刻的，缓出会和身体动作对不上
    private static void drawSpinSlash(BufferBuilder b, Matrix4f m,
                                      float cx, float cy, float cz,
                                      float radius, float baseAngle, float p, float detail) {
        final float[] edge = C_SPIN_EDGE;
        final float[] amber = C_SPIN_AMBER;
        final float[] dust = C_SPIN_DUST;

        float slashY = cy + 0.85f;
        int arcSegments = VisualLod.scaleSegments(SPIN_ARC_SEGMENTS, SPIN_ARC_SEGMENTS_MIN, detail);

        if (p < SPIN_SWEEP_RATIO) {
            float sweep = p / SPIN_SWEEP_RATIO;
            float frontAngle = baseAngle + TAU * sweep;
            float trailLen = Math.min(SPIN_TRAIL_SPAN, TAU * sweep);
            float trailStart = frontAngle - trailLen;

            drawSlashArc(b, m, cx, slashY, cz, radius * 1.02f, radius * 1.16f,
                    trailStart, trailLen, 1f, arcSegments, amber, 0.34f);
            drawSlashArc(b, m, cx, slashY, cz, radius * 0.88f, radius * 1.04f,
                    trailStart, trailLen, 1f, arcSegments, edge, 0.80f);

            float fx = cx + (float) Math.cos(frontAngle) * radius;
            float fz = cz + (float) Math.sin(frontAngle) * radius;
            spark(b, m, fx, fz, slashY, radius * 0.12f + 0.10f, edge, 0.95f);

            band(b, m, cx, cz, cy, radius * 0.45, radius * 1.25,
                    trailStart, trailLen, arcSegments,
                    dust[0], dust[1], dust[2], 0.16f, 0f);
        }

        float tail = smoothstep(SPIN_SWEEP_RATIO - 0.1f, SPIN_SWEEP_RATIO, p)
                * (1f - smoothstep(SPIN_SWEEP_RATIO, 1f, p));
        if (tail > 0f) {
            glowRing(b, m, cx, cz, slashY, radius, arcSegments, edge,
                    0.55f * tail, 0.22f * tail, 0.06, 0.35);
            glowRing(b, m, cx, cz, slashY, radius * 1.06f, arcSegments, amber,
                    0.30f * tail, 0.14f * tail, 0.05, 0.30);
            double dustOuter = radius * (1.25 + 0.25 * smoothstep(SPIN_SWEEP_RATIO, 1f, p));
            band(b, m, cx, cz, cy, radius * 0.4, dustOuter, 0f, TAU, arcSegments,
                    dust[0], dust[1], dust[2], 0.14f * tail, 0f);
        }
    }

    private static void drawPrayerStrike(BufferBuilder b, Matrix4f m,
                                         float cx, float cy, float cz,
                                         float radius, float baseAngle, float p, float detail) {
        final float[] core = C_PRAYER_CORE;
        final float[] gold = C_PRAYER_GOLD;
        final float[] deep = C_PRAYER_DEEP;

        float fade = 1f - smoothstep(0.45f, 1f, p);

        float drop = easeOutCubic(clamp01(p / 0.25f));
        float columnBottom = cy + PRAYER_COLUMN_HEIGHT * (1f - drop);
        float columnTop = cy + PRAYER_COLUMN_HEIGHT;
        if (columnTop > columnBottom && fade > 0f) {
            int columnSegments = VisualLod.scaleSegments(
                    PRAYER_COLUMN_SEGMENTS, PRAYER_COLUMN_SEGMENTS_MIN, detail);
            float segLen = (columnTop - columnBottom) / columnSegments;
            for (int i = 0; i < columnSegments; i++) {
                float y0 = columnBottom + segLen * i;
                float y1 = y0 + segLen;
                float u0 = (float) i / columnSegments;
                float u1 = (float) (i + 1) / columnSegments;
                float a0 = (1f - u0 * 0.85f) * fade;
                float a1 = (1f - u1 * 0.85f) * fade;
                crossQuad(b, m, cx, y0, cz, cx, y1, cz,
                        PRAYER_COLUMN_HALF * 2.1f, gold, 0.20f * a0, 0.20f * a1);
                crossQuad(b, m, cx, y0, cz, cx, y1, cz,
                        PRAYER_COLUMN_HALF, gold, 0.55f * a0, 0.55f * a1);
                crossQuad(b, m, cx, y0, cz, cx, y1, cz,
                        PRAYER_COLUMN_HALF * 0.34f, core, 0.95f * a0, 0.95f * a1);
            }
        }

        float ringP = clamp01((p - 0.15f) / 0.55f);
        if (ringP > 0f && ringP < 1f) {
            double rr = radius * easeOutCubic(ringP);
            float ringFade = 1f - ringP;
            glowRing(b, m, cx, cz, cy, rr, segmentsFor(rr, detail), gold,
                    0.80f * ringFade, 0.35f * ringFade, 0.08, 0.50);
            float ring2 = clamp01((p - 0.28f) / 0.5f);
            if (ring2 > 0f && ring2 < 1f) {
                double rr2 = radius * 0.7 * easeOutCubic(ring2);
                glowRing(b, m, cx, cz, cy, rr2, segmentsFor(rr2, detail), deep,
                        0.45f * (1f - ring2), 0.20f * (1f - ring2), 0.06, 0.38);
            }
        }

        float emblem = smoothstep(0.05f, 0.2f, p) * fade;
        if (emblem > 0f) {
            float pulse = 0.65f + 0.35f * (float) Math.sin(p * 18.0);
            float len = radius * 0.72f;
            double hw = Math.max(0.06, radius * 0.035);
            line(b, m, cx - len, cz, cx + len, cz, cy, hw, core, 0.75f * emblem * pulse, 0.75f * emblem * pulse);
            line(b, m, cx, cz - len, cx, cz + len, cy, hw, core, 0.75f * emblem * pulse, 0.75f * emblem * pulse);
            band(b, m, cx, cz, cy, 0.0, radius * 0.85, 0f, TAU,
                    VisualLod.scaleSegments(28, RING_SEGMENTS_MIN, detail),
                    gold[0], gold[1], gold[2], 0.10f * emblem, 0f);
        }

        float threadPhase = clamp01((p - 0.2f) / 0.8f);
        if (threadPhase > 0f && fade > 0f && VisualLod.keepLayer(detail, PRAYER_THREAD_KEEP_THRESHOLD)) {
            // 角度均布，要按步长抽取不能截断，否则光丝只朝一侧升；角度仍按原始 PRAYER_THREAD_COUNT 算
            int drawnThreads = VisualLod.scale(PRAYER_THREAD_COUNT, detail);
            int threadStep = Math.max(1, PRAYER_THREAD_COUNT / drawnThreads);
            for (int i = 0; i < PRAYER_THREAD_COUNT; i += threadStep) {
                // 演出和朝向无关，带上 baseAngle 只是让每次的光丝分布不一样
                float ang = baseAngle + TAU * i / PRAYER_THREAD_COUNT + i * 0.37f;
                float rr = radius * (0.35f + 0.45f * frac(i * 0.6180339f));
                float tx = cx + (float) Math.cos(ang) * rr;
                float tz = cz + (float) Math.sin(ang) * rr;
                float t = clamp01((threadPhase - i * 0.05f) / 0.7f);
                if (t <= 0f) {
                    continue;
                }
                float y0 = cy + t * 2.2f;
                float y1 = y0 + 0.75f;
                float a = (1f - t) * fade;
                crossQuad(b, m, tx, y0, tz, tx, y1, tz, 0.05f, core, 0.7f * a, 0f);
            }
        }
    }

    private static void drawSlashArc(BufferBuilder b, Matrix4f m,
                                     float cx, float cy, float cz,
                                     float rInner, float rOuter,
                                     float startAngle, float span, float sweep,
                                     int segments, float[] col, float alpha) {
        if (sweep <= 0f || alpha <= 0.002f || rOuter <= rInner) {
            return;
        }
        int drawn = Math.max(1, Math.round(segments * sweep));
        float segAngle = span * sweep / drawn;

        for (int i = 0; i < drawn; i++) {
            float a0 = startAngle + segAngle * i;
            float a1 = a0 + segAngle;
            float u0 = (float) i / drawn;
            float u1 = (float) (i + 1) / drawn;
            float alpha0 = alpha * (float) Math.pow(u0, 1.6);
            float alpha1 = alpha * (float) Math.pow(u1, 1.6);

            float cos0 = (float) Math.cos(a0), sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1), sin1 = (float) Math.sin(a1);

            float ox0 = cx + rOuter * cos0, oz0 = cz + rOuter * sin0;
            float ox1 = cx + rOuter * cos1, oz1 = cz + rOuter * sin1;
            float ix0 = cx + rInner * cos0, iz0 = cz + rInner * sin0;
            float ix1 = cx + rInner * cos1, iz1 = cz + rInner * sin1;

            b.vertex(m, ox0, cy, oz0).color(col[0], col[1], col[2], alpha0).endVertex();
            b.vertex(m, ox1, cy, oz1).color(col[0], col[1], col[2], alpha1).endVertex();
            b.vertex(m, ix1, cy, iz1).color(col[0], col[1], col[2], alpha1).endVertex();

            b.vertex(m, ox0, cy, oz0).color(col[0], col[1], col[2], alpha0).endVertex();
            b.vertex(m, ix1, cy, iz1).color(col[0], col[1], col[2], alpha1).endVertex();
            b.vertex(m, ix0, cy, iz0).color(col[0], col[1], col[2], alpha0).endVertex();
        }
    }

    private static void band(BufferBuilder b, Matrix4f m, float cx, float cz, float cy,
                             double rInner, double rOuter, float startAngle, float span,
                             int segments, float r, float g, float bl,
                             float alphaInner, float alphaOuter) {
        if (alphaInner <= 0.002f && alphaOuter <= 0.002f) {
            return;
        }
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

    // 内部叠三层 band，一次就是 segs × 18 个顶点，segs 要传按细节缩放过的
    private static void glowRing(BufferBuilder b, Matrix4f m, float cx, float cz, float cy,
                                 double radius, int segs, float[] col,
                                 float coreA, float glowA, double coreHalf, double glowSpread) {
        if (radius < 0.05) {
            return;
        }
        float r = col[0], g = col[1], bb = col[2];
        band(b, m, cx, cz, cy, radius + coreHalf, radius + coreHalf + glowSpread,
                0f, TAU, segs, r, g, bb, glowA, 0f);
        band(b, m, cx, cz, cy, Math.max(0.0, radius - coreHalf - glowSpread), radius - coreHalf,
                0f, TAU, segs, r, g, bb, 0f, glowA);
        band(b, m, cx, cz, cy, Math.max(0.0, radius - coreHalf), radius + coreHalf,
                0f, TAU, segs, r, g, bb, coreA, coreA);
    }

    private static void line(BufferBuilder b, Matrix4f m,
                             float x1, float z1, float x2, float z2, float y,
                             double hw, float[] col, float a1, float a2) {
        double dx = x2 - x1, dz = z2 - z1;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0e-6) {
            return;
        }
        double nx = -dz / len * hw;
        double nz = dx / len * hw;
        float ax1 = (float) (x1 + nx), az1 = (float) (z1 + nz);
        float ax2 = (float) (x1 - nx), az2 = (float) (z1 - nz);
        float bx1 = (float) (x2 + nx), bz1 = (float) (z2 + nz);
        float bx2 = (float) (x2 - nx), bz2 = (float) (z2 - nz);

        b.vertex(m, ax1, y, az1).color(col[0], col[1], col[2], a1).endVertex();
        b.vertex(m, bx1, y, bz1).color(col[0], col[1], col[2], a2).endVertex();
        b.vertex(m, bx2, y, bz2).color(col[0], col[1], col[2], a2).endVertex();

        b.vertex(m, ax1, y, az1).color(col[0], col[1], col[2], a1).endVertex();
        b.vertex(m, bx2, y, bz2).color(col[0], col[1], col[2], a2).endVertex();
        b.vertex(m, ax2, y, az2).color(col[0], col[1], col[2], a1).endVertex();
    }

    private static void spark(BufferBuilder b, Matrix4f m, float px, float pz, float y,
                              float size, float[] col, float alpha) {
        if (alpha <= 0.004f || size <= 1.0e-4f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];

        float p0x = px, p0z = pz - size;
        float p1x = px + size, p1z = pz;
        float p2x = px, p2z = pz + size;
        float p3x = px - size, p3z = pz;

        sparkTri(b, m, px, y, pz, p0x, p0z, p1x, p1z, r, g, bl, alpha);
        sparkTri(b, m, px, y, pz, p1x, p1z, p2x, p2z, r, g, bl, alpha);
        sparkTri(b, m, px, y, pz, p2x, p2z, p3x, p3z, r, g, bl, alpha);
        sparkTri(b, m, px, y, pz, p3x, p3z, p0x, p0z, r, g, bl, alpha);
    }

    private static void sparkTri(BufferBuilder b, Matrix4f m,
                                 float cx, float y, float cz,
                                 float ax, float az, float bx, float bz,
                                 float r, float g, float bl, float alpha) {
        b.vertex(m, cx, y, cz).color(r, g, bl, alpha).endVertex();
        b.vertex(m, ax, y, az).color(r, g, bl, 0f).endVertex();
        b.vertex(m, bx, y, bz).color(r, g, bl, 0f).endVertex();
    }

    // 沿世界 X、Z 各画一面，任意水平视角都看得见，省掉 billboard 计算
    private static void crossQuad(BufferBuilder b, Matrix4f m,
                                  float x1, float y1, float z1,
                                  float x2, float y2, float z2,
                                  float hw, float[] col, float a1, float a2) {
        if (a1 <= 0.002f && a2 <= 0.002f) {
            return;
        }
        float r = col[0], g = col[1], bb = col[2];
        quad(b, m, x1 - hw, y1, z1, x1 + hw, y1, z1, x2 + hw, y2, z2, x2 - hw, y2, z2, r, g, bb, a1, a2);
        quad(b, m, x1, y1, z1 - hw, x1, y1, z1 + hw, x2, y2, z2 + hw, x2, y2, z2 - hw, r, g, bb, a1, a2);
    }

    private static void quad(BufferBuilder b, Matrix4f m,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cxp, float cyp, float czp, float dx, float dy, float dz,
                             float r, float g, float bb, float aAB, float aCD) {
        b.vertex(m, ax, ay, az).color(r, g, bb, aAB).endVertex();
        b.vertex(m, bx, by, bz).color(r, g, bb, aAB).endVertex();
        b.vertex(m, cxp, cyp, czp).color(r, g, bb, aCD).endVertex();

        b.vertex(m, ax, ay, az).color(r, g, bb, aAB).endVertex();
        b.vertex(m, cxp, cyp, czp).color(r, g, bb, aCD).endVertex();
        b.vertex(m, dx, dy, dz).color(r, g, bb, aCD).endVertex();
    }

    // 颜色全是常量，只有 alpha 在变；以后要随时间变色就走 VisualColor.*Into(dst, ...) 加复用缓冲，别再用返回新数组的写法

    private static int segmentsFor(double radius) {
        int v = (int) (radius * 4);
        if (v < 28) {
            return 28;
        }
        return Math.min(v, 56);
    }

    private static int segmentsFor(double radius, float detail) {
        return VisualLod.scaleSegments(segmentsFor(radius), RING_SEGMENTS_MIN, detail);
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

    private static float frac(float x) {
        return x - (float) Math.floor(x);
    }

    private static float clamp01(float v) {
        if (v < 0f) {
            return 0f;
        }
        return Math.min(v, 1f);
    }
}
