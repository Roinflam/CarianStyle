package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.client.RenderLevelStageEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.joml.Matrix4f;
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;
import pers.roinflam.carianstyle.network.HowlShabririSyncHelper;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 嘶吼不是 MobEffect，hasEffect 用不上；层数存在 DynamicAttributeManager 里，客户端那份是空的，
// 所以由 HowlShabririSyncHelper 一层一个序列号同步过来，这边逐个探测，命中哪个就是几层。
// 层数刻痕和瞳孔不参与 LOD 削减：刻痕是唯一能数出层数的元素，削掉就看不出还差几层。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class HowlShabririRenderer {

    // 不能大于 SharedEntityQuery.QUERY_RANGE，不然会漏实体
    private static final double CULL = 48.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);

    // 用差值再转 float：currentTimeMillis()/1000f 约 1.7e9，超出 float 精度，逐帧算出来一样，动画不动
    private static final long START_MILLIS = System.currentTimeMillis();

    private static final int FRENZY_YELLOW = 0xFFE020;
    private static final int FRENZY_ORANGE = 0xFF6A1A;
    private static final int SCLERA_PALE = 0xF2E4B0;
    private static final int BLOOD_IRIS = 0xC81028;
    private static final int PUPIL_DARK = 0x1A0608;

    // C_ 开头的是类加载时解包好的常量数组，只读：当 VisualColor.*Into 的 dst 传进去会永久污染这个配色
    private static final float[] C_YELLOW = VisualColor.constant(FRENZY_YELLOW);
    private static final float[] C_ORANGE = VisualColor.constant(FRENZY_ORANGE);
    private static final float[] C_SCLERA = VisualColor.constant(SCLERA_PALE);
    private static final float[] C_IRIS = VisualColor.constant(BLOOD_IRIS);
    private static final float[] C_PUPIL = VisualColor.constant(PUPIL_DARK);

    private static final float EYE_HEIGHT_FACTOR = 1.32f;
    private static final float EYE_HALF_WIDTH_FACTOR = 0.5f;
    private static final float EYE_WIDTH_PER_LAYER = 0.07f;
    private static final float EYE_ASPECT = 0.52f;
    private static final int EYE_SEGMENTS = 20;
    private static final int EYE_SEGMENTS_MIN = 8;
    private static final float EYE_RIM_HALF = 0.022f;
    private static final float EYE_BASE_ALPHA = 0.88f;

    private static final float IRIS_RATIO = 0.78f;
    private static final float PUPIL_RATIO_BASE = 0.55f;
    private static final float PUPIL_SHRINK_PER_LAYER = 0.06f;
    private static final int IRIS_SEGMENTS = 14;
    private static final int IRIS_SEGMENTS_MIN = 6;

    private static final int VEINS_PER_LAYER = 2;
    private static final float VEIN_KEEP_THRESHOLD = 0.5f;

    private static final float TALLY_DROP_RATIO = 1.75f;
    private static final float TALLY_HALF_HEIGHT = 0.055f;
    private static final float TALLY_HALF_WIDTH = 0.018f;
    private static final float TALLY_SPACING = 0.062f;
    private static final float TALLY_ALPHA = 0.95f;

    private static final int JITTER_PER_LAYER = 2;
    private static final int JITTER_SEGMENTS = 3;
    private static final float JITTER_RADIUS_FACTOR = 0.72f;
    private static final float JITTER_LENGTH_FACTOR = 0.3f;
    private static final float JITTER_HALF_WIDTH = 0.022f;
    private static final float JITTER_SPEED = 14f;
    private static final float JITTER_ALPHA = 0.6f;
    private static final float JITTER_KEEP_THRESHOLD = 0.45f;

    private HowlShabririRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 放在任何实体查询和几何计算之前，放进循环里就只省掉了绘制
        if (!VisualToggle.isEnabled(VisualEffectType.HOWL_SHABRIRI)) {
            return;
        }
        BufferBuilder builder = VisualBatch.builder();
        if (builder == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        Vec3 cam = VisualBatch.cameraPosition();
        if (cam == null) {
            return;
        }
        List<LivingEntity> candidates = SharedEntityQuery.livingEntitiesNearCamera(mc, cam);
        if (candidates.isEmpty()) {
            return;
        }

        Matrix4f matrix = VisualBatch.matrix();
        float rgX = VisualBatch.rightX();
        float rgY = VisualBatch.rightY();
        float rgZ = VisualBatch.rightZ();
        float upX = VisualBatch.upX();
        float upY = VisualBatch.upY();
        float upZ = VisualBatch.upZ();

        float partial = VisualBatch.partialTick();
        float time = (System.currentTimeMillis() - START_MILLIS) / 1000f;

        for (LivingEntity entity : candidates) {
            int layer = layerOf(entity.getId());
            if (layer <= 0) {
                continue;
            }

            double ex = Mth.lerp((double) partial, entity.xo, entity.getX());
            double ey = Mth.lerp((double) partial, entity.yo, entity.getY());
            double ez = Mth.lerp((double) partial, entity.zo, entity.getZ());

            double dx = ex - cam.x;
            double dy = ey - cam.y;
            double dz = ez - cam.z;
            double distSqr = dx * dx + dy * dy + dz * dz;
            if (distSqr > CULL_SQR) {
                continue;
            }

            float detail = VisualLod.detail(distSqr);
            VisualLod.countInstance();

            float width = entity.getBbWidth();
            float height = entity.getBbHeight();

            float rx = (float) dx;
            float ryFoot = (float) dy;
            float rz = (float) dz;

            boolean atMax = layer >= HowlShabririSyncHelper.HOWL_TIER_COUNT;

            float eyeY = ryFoot + height * EYE_HEIGHT_FACTOR;
            float pulse = 0.82f + 0.18f * Mth.sin(time * (atMax ? 7.5f : 3.2f) + entity.getId());

            drawEye(builder, matrix, rx, eyeY, rz, width, layer, atMax, pulse, time,
                    entity.getId(), rgX, rgY, rgZ, upX, upY, upZ, detail);
            drawTallyMarks(builder, matrix, rx, eyeY, rz, width, layer, pulse,
                    rgX, rgY, rgZ, upX, upY, upZ);

            if (VisualLod.keepLayer(detail, JITTER_KEEP_THRESHOLD)) {
                drawFrenzyJitters(builder, matrix, rx, ryFoot, rz, width, height, layer, atMax,
                        time, entity.getId(), detail);
            }
        }
    }

    private static int layerOf(int entityId) {
        for (int amp = 0; amp < HowlShabririSyncHelper.HOWL_TIER_COUNT; amp++) {
            if (ClientSyncEffectManager.shouldRenderEffect(
                    HowlShabririSyncHelper.serialFor(amp), entityId)) {
                return amp + 1;
            }
        }
        return 0;
    }

    private static void drawEye(BufferBuilder b, Matrix4f m,
                                float cx, float cy, float cz, float width,
                                int layer, boolean atMax, float pulse, float time, int seedId,
                                float rgX, float rgY, float rgZ,
                                float upX, float upY, float upZ, float detail) {
        float halfW = width * EYE_HALF_WIDTH_FACTOR * (1f + EYE_WIDTH_PER_LAYER * layer) * pulse;
        float halfH = halfW * EYE_ASPECT;
        if (halfW <= 0.02f) {
            return;
        }
        float alpha = EYE_BASE_ALPHA * pulse;
        int segments = VisualLod.scaleSegments(EYE_SEGMENTS, EYE_SEGMENTS_MIN, detail);

        float prevU = -halfW;
        float prevV = 0f;
        for (int i = 1; i <= segments; i++) {
            float t = -1f + 2f * i / segments;
            float u = t * halfW;
            float v = halfH * almond(t);
            planeQuad(b, m, cx, cy, cz, rgX, rgY, rgZ, upX, upY, upZ,
                    prevU, 0f, u, 0f, u, v, prevU, prevV,
                    C_SCLERA, alpha * 0.55f);
            planeQuad(b, m, cx, cy, cz, rgX, rgY, rgZ, upX, upY, upZ,
                    prevU, 0f, u, 0f, u, -v, prevU, -prevV,
                    C_SCLERA, alpha * 0.55f);
            prevU = u;
            prevV = v;
        }

        prevU = -halfW;
        prevV = 0f;
        for (int i = 1; i <= segments; i++) {
            float t = -1f + 2f * i / segments;
            float u = t * halfW;
            float v = halfH * almond(t);
            planeLine(b, m, cx, cy, cz, rgX, rgY, rgZ, upX, upY, upZ,
                    prevU, prevV, u, v, EYE_RIM_HALF, C_ORANGE, alpha, alpha);
            planeLine(b, m, cx, cy, cz, rgX, rgY, rgZ, upX, upY, upZ,
                    prevU, -prevV, u, -v, EYE_RIM_HALF, C_ORANGE, alpha, alpha);
            prevU = u;
            prevV = v;
        }

        int irisSeg = VisualLod.scaleSegments(IRIS_SEGMENTS, IRIS_SEGMENTS_MIN, detail);
        float irisR = halfH * IRIS_RATIO;
        float pupilRatio = Math.max(0.18f, PUPIL_RATIO_BASE - PUPIL_SHRINK_PER_LAYER * layer);
        float gazeU = Mth.sin(time * 0.8f + seedId * 0.7f) * halfW * 0.16f;
        planeDisc(b, m, cx, cy, cz, rgX, rgY, rgZ, upX, upY, upZ,
                gazeU, 0f, irisR, irisSeg, C_IRIS, alpha, alpha * 0.35f);
        planeDisc(b, m, cx, cy, cz, rgX, rgY, rgZ, upX, upY, upZ,
                gazeU, 0f, irisR * pupilRatio, irisSeg, C_PUPIL, alpha, alpha);

        if (VisualLod.keepLayer(detail, VEIN_KEEP_THRESHOLD)) {
            int veins = layer * VEINS_PER_LAYER;
            for (int i = 0; i < veins; i++) {
                boolean right = (i % 2 == 0);
                float spread = ((i / 2) + 1) / (float) (veins / 2 + 1);
                float startU = (right ? 1f : -1f) * irisR * 0.9f + gazeU;
                float endU = (right ? 1f : -1f) * halfW * (0.55f + 0.4f * spread);
                float endV = halfH * (0.28f - 0.56f * ((i * 0.37f) % 1f));
                planeLine(b, m, cx, cy, cz, rgX, rgY, rgZ, upX, upY, upZ,
                        startU, 0f, endU, endV, EYE_RIM_HALF * 0.55f,
                        C_IRIS, alpha * 0.7f, 0f);
            }
        }

        if (atMax) {
            float burst = 0.5f + 0.5f * Mth.sin(time * 6f + seedId);
            planeRing(b, m, cx, cy, cz, rgX, rgY, rgZ, upX, upY, upZ,
                    halfW * 1.06f, halfW * (1.3f + 0.12f * burst), segments,
                    C_YELLOW, 0.42f * burst, 0f);
        }
    }

    // 指数取 0.7 而不是圆的 0.5：两端收得更尖，画出来有眼角；用 sqrt 只是个椭圆片
    private static float almond(float t) {
        float s = 1f - t * t;
        if (s <= 0f) {
            return 0f;
        }
        return (float) Math.pow(s, 0.7);
    }

    // 不接 detail、不参与削减：满层也才 36 个顶点，削掉就看不出还差几层
    private static void drawTallyMarks(BufferBuilder b, Matrix4f m,
                                       float cx, float cy, float cz, float width,
                                       int layer, float pulse,
                                       float rgX, float rgY, float rgZ,
                                       float upX, float upY, float upZ) {
        float halfW = width * EYE_HALF_WIDTH_FACTOR * (1f + EYE_WIDTH_PER_LAYER * layer) * pulse;
        float halfH = halfW * EYE_ASPECT;
        float baseV = -halfH * TALLY_DROP_RATIO;
        float totalWidth = TALLY_SPACING * (layer - 1);
        float startU = -totalWidth * 0.5f;

        for (int i = 0; i < layer; i++) {
            float u = startU + TALLY_SPACING * i;
            boolean newest = (i == layer - 1);
            float[] col = newest ? C_YELLOW : C_ORANGE;
            float a = TALLY_ALPHA * (newest ? 1f : 0.75f) * pulse;
            planeQuad(b, m, cx, cy, cz, rgX, rgY, rgZ, upX, upY, upZ,
                    u - TALLY_HALF_WIDTH, baseV - TALLY_HALF_HEIGHT,
                    u + TALLY_HALF_WIDTH, baseV - TALLY_HALF_HEIGHT,
                    u + TALLY_HALF_WIDTH, baseV + TALLY_HALF_HEIGHT,
                    u - TALLY_HALF_WIDTH, baseV + TALLY_HALF_HEIGHT,
                    col, a);
        }
    }

    private static void drawFrenzyJitters(BufferBuilder b, Matrix4f m,
                                          float cx, float cyFoot, float cz,
                                          float width, float height,
                                          int layer, boolean atMax,
                                          float time, int seedId, float detail) {
        int baseCount = layer * JITTER_PER_LAYER;
        int count = VisualLod.scale(baseCount, detail);
        float radius = width * JITTER_RADIUS_FACTOR;
        float len = height * JITTER_LENGTH_FACTOR;
        float amp = (atMax ? 0.13f : 0.08f) * width;

        for (int i = 0; i < count; i++) {
            long s = seedFor(seedId, i + 400);
            float ang = rngFloat(s) * TAU;
            s = rngNext(s);
            float heightFrac = 0.25f + 0.6f * rngFloat(s);
            s = rngNext(s);
            float phase = rngFloat(s) * TAU;

            float ca = Mth.cos(ang);
            float sa = Mth.sin(ang);
            float baseX = cx + ca * radius;
            float baseZ = cz + sa * radius;
            float baseY = cyFoot + height * heightFrac;

            float px = baseX;
            float py = baseY;
            float pz = baseZ;
            for (int seg = 1; seg <= JITTER_SEGMENTS; seg++) {
                float u = (float) seg / JITTER_SEGMENTS;
                float wobble = Mth.sin(time * JITTER_SPEED + phase + seg * 1.7f) * amp;
                float qx = baseX + (-sa) * wobble + ca * len * u * 0.35f;
                float qz = baseZ + ca * wobble + sa * len * u * 0.35f;
                float qy = baseY + len * u;
                float a = JITTER_ALPHA * (1f - u * 0.8f);
                float[] col = (u < 0.5f) ? C_YELLOW : C_ORANGE;
                worldLine(b, m, px, py, pz, qx, qy, qz, JITTER_HALF_WIDTH, col, a, a * 0.4f);
                px = qx;
                py = qy;
                pz = qz;
            }
        }
    }

    private static void planeQuad(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float rgX, float rgY, float rgZ,
                                  float upX, float upY, float upZ,
                                  float u1, float v1, float u2, float v2,
                                  float u3, float v3, float u4, float v4,
                                  float[] col, float alpha) {
        if (alpha <= 0.004f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];

        float x1 = cx + rgX * u1 + upX * v1, y1 = cy + rgY * u1 + upY * v1, z1 = cz + rgZ * u1 + upZ * v1;
        float x2 = cx + rgX * u2 + upX * v2, y2 = cy + rgY * u2 + upY * v2, z2 = cz + rgZ * u2 + upZ * v2;
        float x3 = cx + rgX * u3 + upX * v3, y3 = cy + rgY * u3 + upY * v3, z3 = cz + rgZ * u3 + upZ * v3;
        float x4 = cx + rgX * u4 + upX * v4, y4 = cy + rgY * u4 + upY * v4, z4 = cz + rgZ * u4 + upZ * v4;

        b.vertex(m, x1, y1, z1).color(r, g, bl, alpha).endVertex();
        b.vertex(m, x2, y2, z2).color(r, g, bl, alpha).endVertex();
        b.vertex(m, x3, y3, z3).color(r, g, bl, alpha).endVertex();

        b.vertex(m, x1, y1, z1).color(r, g, bl, alpha).endVertex();
        b.vertex(m, x3, y3, z3).color(r, g, bl, alpha).endVertex();
        b.vertex(m, x4, y4, z4).color(r, g, bl, alpha).endVertex();
    }

    private static void planeLine(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float rgX, float rgY, float rgZ,
                                  float upX, float upY, float upZ,
                                  float u1, float v1, float u2, float v2,
                                  float hw, float[] col, float a1, float a2) {
        if (a1 <= 0.004f && a2 <= 0.004f) {
            return;
        }
        float du = u2 - u1;
        float dv = v2 - v1;
        float len = Mth.sqrt(du * du + dv * dv);
        if (len < 1.0e-6f) {
            return;
        }
        float nu = -dv / len * hw;
        float nv = du / len * hw;

        float r = col[0], g = col[1], bl = col[2];

        float au1 = u1 + nu, av1 = v1 + nv;
        float au2 = u1 - nu, av2 = v1 - nv;
        float bu1 = u2 + nu, bv1 = v2 + nv;
        float bu2 = u2 - nu, bv2 = v2 - nv;

        float ax1 = cx + rgX * au1 + upX * av1, ay1 = cy + rgY * au1 + upY * av1, az1 = cz + rgZ * au1 + upZ * av1;
        float ax2 = cx + rgX * au2 + upX * av2, ay2 = cy + rgY * au2 + upY * av2, az2 = cz + rgZ * au2 + upZ * av2;
        float bx1 = cx + rgX * bu1 + upX * bv1, by1 = cy + rgY * bu1 + upY * bv1, bz1 = cz + rgZ * bu1 + upZ * bv1;
        float bx2 = cx + rgX * bu2 + upX * bv2, by2 = cy + rgY * bu2 + upY * bv2, bz2 = cz + rgZ * bu2 + upZ * bv2;

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx1, by1, bz1).color(r, g, bl, a2).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();
        b.vertex(m, ax2, ay2, az2).color(r, g, bl, a1).endVertex();
    }

    private static void planeDisc(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float rgX, float rgY, float rgZ,
                                  float upX, float upY, float upZ,
                                  float cu, float cv, float radius, int segments,
                                  float[] col, float centerAlpha, float edgeAlpha) {
        if (radius <= 1.0e-4f || (centerAlpha <= 0.004f && edgeAlpha <= 0.004f)) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float ox = cx + rgX * cu + upX * cv;
        float oy = cy + rgY * cu + upY * cv;
        float oz = cz + rgZ * cu + upZ * cv;

        float pex = 0f, pey = 0f, pez = 0f;
        for (int i = 0; i <= segments; i++) {
            float ang = TAU * i / segments;
            float eu = Mth.cos(ang) * radius;
            float ev = Mth.sin(ang) * radius;
            float ex = ox + rgX * eu + upX * ev;
            float ey = oy + rgY * eu + upY * ev;
            float ez = oz + rgZ * eu + upZ * ev;
            if (i > 0) {
                b.vertex(m, ox, oy, oz).color(r, g, bl, centerAlpha).endVertex();
                b.vertex(m, pex, pey, pez).color(r, g, bl, edgeAlpha).endVertex();
                b.vertex(m, ex, ey, ez).color(r, g, bl, edgeAlpha).endVertex();
            }
            pex = ex;
            pey = ey;
            pez = ez;
        }
    }

    private static void planeRing(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float rgX, float rgY, float rgZ,
                                  float upX, float upY, float upZ,
                                  float rInner, float rOuter, int segments,
                                  float[] col, float alphaInner, float alphaOuter) {
        if (rOuter <= rInner || segments < 3) {
            return;
        }
        if (alphaInner <= 0.004f && alphaOuter <= 0.004f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float prevCos = 1f;
        float prevSin = 0f;
        for (int i = 1; i <= segments; i++) {
            float a = TAU * i / segments;
            float ca = Mth.cos(a);
            float sa = Mth.sin(a);

            float ox0 = cx + (rgX * prevCos + upX * prevSin) * rOuter;
            float oy0 = cy + (rgY * prevCos + upY * prevSin) * rOuter;
            float oz0 = cz + (rgZ * prevCos + upZ * prevSin) * rOuter;
            float ox1 = cx + (rgX * ca + upX * sa) * rOuter;
            float oy1 = cy + (rgY * ca + upY * sa) * rOuter;
            float oz1 = cz + (rgZ * ca + upZ * sa) * rOuter;
            float ix0 = cx + (rgX * prevCos + upX * prevSin) * rInner;
            float iy0 = cy + (rgY * prevCos + upY * prevSin) * rInner;
            float iz0 = cz + (rgZ * prevCos + upZ * prevSin) * rInner;
            float ix1 = cx + (rgX * ca + upX * sa) * rInner;
            float iy1 = cy + (rgY * ca + upY * sa) * rInner;
            float iz1 = cz + (rgZ * ca + upZ * sa) * rInner;

            b.vertex(m, ox0, oy0, oz0).color(r, g, bl, alphaOuter).endVertex();
            b.vertex(m, ox1, oy1, oz1).color(r, g, bl, alphaOuter).endVertex();
            b.vertex(m, ix1, iy1, iz1).color(r, g, bl, alphaInner).endVertex();

            b.vertex(m, ox0, oy0, oz0).color(r, g, bl, alphaOuter).endVertex();
            b.vertex(m, ix1, iy1, iz1).color(r, g, bl, alphaInner).endVertex();
            b.vertex(m, ix0, iy0, iz0).color(r, g, bl, alphaInner).endVertex();

            prevCos = ca;
            prevSin = sa;
        }
    }

    // 抖线不用 billboard：绕身体一圈的线做成 billboard 会全部正对相机，没了环绕感
    private static void worldLine(BufferBuilder b, Matrix4f m,
                                  float x1, float y1, float z1,
                                  float x2, float y2, float z2,
                                  float hw, float[] col, float a1, float a2) {
        if (a1 <= 0.004f && a2 <= 0.004f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        worldQuad(b, m, x1 - hw, y1, z1, x1 + hw, y1, z1, x2 + hw, y2, z2, x2 - hw, y2, z2, r, g, bl, a1, a2);
        worldQuad(b, m, x1, y1, z1 - hw, x1, y1, z1 + hw, x2, y2, z2 + hw, x2, y2, z2 - hw, r, g, bl, a1, a2);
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

    private static long seedFor(int entityId, int index) {
        long s = (entityId * 0x9E3779B97F4A7C15L) ^ ((index + 1L) * 0x85EBCA6BL);
        s ^= (s >>> 29);
        return s == 0L ? 0x9E3779B97F4A7C15L : s;
    }

    private static long rngNext(long s) {
        s ^= s << 13;
        s ^= s >>> 7;
        s ^= s << 17;
        return s;
    }

    private static float rngFloat(long s) {
        return ((s >>> 40) & 0xFFFFFFL) / (float) 0x1000000;
    }
}
