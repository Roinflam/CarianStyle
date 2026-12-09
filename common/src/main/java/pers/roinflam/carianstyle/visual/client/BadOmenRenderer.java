package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.client.RenderLevelStageEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.joml.Matrix4f;
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.network.BadOmenSyncHandler;
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import javax.annotation.Nullable;
import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 噩兆附魔对已带噩兆的目标多打 50%，这套视觉首要是让人一眼看出目标身上有没有噩兆。
// 模组里红色系的演出已经很多，所以主体用墨黑，暗锈红只点缀尖端和描边，标志物用只有这里才有的尖刺。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class BadOmenRenderer {

    // 不能大于 SharedEntityQuery.QUERY_RANGE，不然会漏实体
    private static final double CULL = 48.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);
    private static final float Y_OFFSET = 0.02f;
    private static final long START_MILLIS = System.currentTimeMillis();

    private static final int POOL_SEGMENTS_MIN = 8;
    // 每段弧只占 30°，细分 2 段已经够平滑；降到 1 弧会变成直弦，断环看着像碎六边形
    private static final int RING_SUB_MIN = 2;

    private static final int OMEN_BLACK = 0x140A12;
    private static final int OMEN_RUST = 0x6E1F1A;
    private static final int OMEN_SICK_GOLD = 0x8A7A2E;

    private static final float OOZE_HEAD_MIX = 0.45f;

    // C_ 开头的是类加载时解包好的常量，只读：Java 数组没法设成不可变，
    // 误当 VisualColor.*Into 的 dst 传进去，这个配色以后每帧都是错的
    private static final float[] C_OMEN_BLACK = VisualColor.constant(OMEN_BLACK);
    private static final float[] C_OMEN_RUST = VisualColor.constant(OMEN_RUST);
    private static final float[] C_OMEN_SICK_GOLD = VisualColor.constant(OMEN_SICK_GOLD);

    // 用静态块算，不直接写一个混好的十六进制值：写死要四舍五入一次，会有通道差 1/255
    private static final float[] C_OOZE_HEAD = new float[VisualColor.RGB];

    static {
        VisualColor.mixInto(C_OOZE_HEAD, C_OMEN_BLACK, C_OMEN_RUST, OOZE_HEAD_MIX);
    }

    // 写进去就马上用掉，不跨调用留。只有 drawCurseRing 和 drawBlightPool 用，两个顺序调用、不嵌套，一个缓冲够。
    private static final float[] SCRATCH = new float[VisualColor.RGB];

    private static final int THORN_COUNT = 7;
    private static final float THORN_RADIUS_FACTOR = 0.72f;
    private static final float THORN_HEIGHT_FACTOR = 0.62f;
    private static final float THORN_BASE_HALF = 0.075f;
    private static final float THORN_LEAN = 0.32f;
    private static final float THORN_PULSE_SPEED = 0.9f;
    private static final float THORN_ORBIT_SPEED = 0.12f;
    private static final float THORN_BASE_ALPHA = 0.82f;

    private static final float RING_HEIGHT_FACTOR = 1.25f;
    private static final float RING_RADIUS_FACTOR = 0.6f;
    private static final int RING_DASHES = 6;
    private static final float RING_FILL_RATIO = 0.5f;
    private static final float RING_ROT_SPEED = -0.45f;
    private static final float RING_BASE_ALPHA = 0.7f;
    private static final int RING_SUB = 3;

    private static final int OOZE_COUNT = 8;
    private static final float OOZE_FALL_SPEED = 0.42f;
    private static final float OOZE_START_HEIGHT_FACTOR = 0.75f;
    private static final float OOZE_HALF_WIDTH = 0.032f;
    private static final float OOZE_BASE_ALPHA = 0.75f;

    private static final int POOL_SEGMENTS = 24;
    private static final float POOL_RADIUS_FACTOR = 1.25f;
    private static final float POOL_BASE_ALPHA = 0.42f;

    private BadOmenRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 开关要判断在实体查询和几何计算之前，放进循环里就只省掉了绘制
        if (!VisualToggle.isEnabled(VisualEffectType.BAD_OMEN)) {
            return;
        }
        BufferBuilder builder = VisualBatch.builder();
        if (builder == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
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

        MobEffect badOmen = CarianStylePotion.BAD_OMEN.get();

        Matrix4f matrix = VisualBatch.matrix();
        float partial = VisualBatch.partialTick();
        float time = (System.currentTimeMillis() - START_MILLIS) / 1000f;

        for (LivingEntity entity : candidates) {
            if (!hasBadOmen(entity, badOmen)) {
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
            // 这个渲染器本身很轻，接 VisualLod 主要就为这一行：有渲染器不登记，全局 crowdFactor 就算不准
            VisualLod.countInstance();

            float width = entity.getBbWidth();
            float height = entity.getBbHeight();

            float rx = (float) dx;
            float ryFoot = (float) dy;
            float rz = (float) dz;

            drawBlightPool(builder, matrix, rx, ryFoot + Y_OFFSET, rz, width, time, entity.getId(), detail);
            drawOoze(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(), detail);
            drawThorns(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId());
            drawCurseRing(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(), detail);
        }
    }

    private static boolean hasBadOmen(LivingEntity entity, @Nullable MobEffect badOmen) {
        if (badOmen != null && entity.hasEffect(badOmen)) {
            return true;
        }
        return ClientSyncEffectManager.shouldRenderEffect(
                BadOmenSyncHandler.BAD_OMEN_SERIAL, entity.getId());
    }

    // 不参与 LOD：7 根才 42 顶点，却是认出噩兆的唯一依据，角度又是均布的，少一根就不对称
    private static void drawThorns(BufferBuilder b, Matrix4f m,
                                   float cx, float cyFoot, float cz,
                                   float width, float height,
                                   float time, int seedId) {
        float radius = width * THORN_RADIUS_FACTOR;
        float baseHeight = height * THORN_HEIGHT_FACTOR;
        float orbit = time * THORN_ORBIT_SPEED + seedId * 0.5f;

        final float[] black = C_OMEN_BLACK;
        final float[] rust = C_OMEN_RUST;

        for (int i = 0; i < THORN_COUNT; i++) {
            long s = seedFor(seedId, i + 300);
            float lenRand = 0.65f + 0.6f * rngFloat(s);
            s = rngNext(s);
            float pulsePhase = rngFloat(s) * TAU;
            s = rngNext(s);
            float angJitter = (rngFloat(s) - 0.5f) * 0.35f;

            float ang = orbit + TAU * i / THORN_COUNT + angJitter;
            float cosA = (float) Math.cos(ang);
            float sinA = (float) Math.sin(ang);

            float pulse = 0.8f + 0.2f * Mth.sin(time * THORN_PULSE_SPEED + pulsePhase);
            float thornLen = baseHeight * lenRand * pulse;

            float bx = cx + cosA * radius;
            float bz = cz + sinA * radius;
            float lean = thornLen * THORN_LEAN;
            float tx = cx + cosA * (radius + lean);
            float tz = cz + sinA * (radius + lean);
            float ty = cyFoot + thornLen;

            float alpha = THORN_BASE_ALPHA * pulse;
            thornSpike(b, m, bx, cyFoot + Y_OFFSET, bz, tx, ty, tz,
                    THORN_BASE_HALF, black, rust, alpha);
        }
    }

    private static void thornSpike(BufferBuilder b, Matrix4f m,
                                   float bx, float by, float bz,
                                   float tx, float ty, float tz,
                                   float hw, float[] colBase, float[] colTip, float alpha) {
        if (alpha <= 0.002f) {
            return;
        }
        float tipAlpha = alpha * 0.85f;
        triangle(b, m,
                bx - hw, by, bz, bx + hw, by, bz, tx, ty, tz,
                colBase, alpha, colTip, tipAlpha);
        triangle(b, m,
                bx, by, bz - hw, bx, by, bz + hw, tx, ty, tz,
                colBase, alpha, colTip, tipAlpha);
    }

    // 同时读 colA 和 colB，两个不能是同一个可写缓冲
    private static void triangle(BufferBuilder b, Matrix4f m,
                                 float ax, float ay, float az,
                                 float bx, float by, float bz,
                                 float cx, float cy, float cz,
                                 float[] colA, float alphaA, float[] colB, float alphaB) {
        b.vertex(m, ax, ay, az).color(colA[0], colA[1], colA[2], alphaA).endVertex();
        b.vertex(m, bx, by, bz).color(colA[0], colA[1], colA[2], alphaA).endVertex();
        b.vertex(m, cx, cy, cz).color(colB[0], colB[1], colB[2], alphaB).endVertex();
    }

    // LOD 只缩每段的细分，6 段不削：断环靠这 6 段的规律间隔，抽掉一半就成碎环了。
    // 反着转是故意的，模组里别的旋转演出几乎都是顺向。
    private static void drawCurseRing(BufferBuilder b, Matrix4f m,
                                      float cx, float cyFoot, float cz,
                                      float width, float height,
                                      float time, int seedId, float detail) {
        float ringY = cyFoot + height * RING_HEIGHT_FACTOR;
        float radius = width * RING_RADIUS_FACTOR;
        float rot = time * RING_ROT_SPEED + seedId * 0.3f;
        float pulse = 0.72f + 0.28f * Mth.sin(time * 1.1f + seedId * 0.8f);
        float alpha = RING_BASE_ALPHA * pulse;

        final float[] black = C_OMEN_BLACK;
        final float[] gold = C_OMEN_SICK_GOLD;

        float rInner = radius * 0.86f;
        float rOuter = radius;
        final int sub = VisualLod.scaleSegments(RING_SUB, RING_SUB_MIN, detail);

        for (int i = 0; i < RING_DASHES; i++) {
            float a0 = rot + TAU * i / RING_DASHES;
            float a1 = a0 + (TAU / RING_DASHES) * RING_FILL_RATIO;

            float prevOx = 0f, prevOz = 0f, prevIx = 0f, prevIz = 0f;
            for (int sIdx = 0; sIdx <= sub; sIdx++) {
                float a = a0 + (a1 - a0) * sIdx / sub;
                float cosA = (float) Math.cos(a);
                float sinA = (float) Math.sin(a);
                float ox = cx + rOuter * cosA, oz = cz + rOuter * sinA;
                float ix = cx + rInner * cosA, iz = cz + rInner * sinA;

                if (sIdx > 0) {
                    float u = (float) sIdx / sub;
                    float edgeness = Math.abs(u - 0.5f) * 2f;
                    VisualColor.mixInto(SCRATCH, black, gold, edgeness * 0.7f);

                    b.vertex(m, prevOx, ringY, prevOz)
                            .color(SCRATCH[0], SCRATCH[1], SCRATCH[2], alpha).endVertex();
                    b.vertex(m, ox, ringY, oz)
                            .color(SCRATCH[0], SCRATCH[1], SCRATCH[2], alpha).endVertex();
                    b.vertex(m, ix, ringY, iz)
                            .color(SCRATCH[0], SCRATCH[1], SCRATCH[2], alpha).endVertex();

                    b.vertex(m, prevOx, ringY, prevOz)
                            .color(SCRATCH[0], SCRATCH[1], SCRATCH[2], alpha).endVertex();
                    b.vertex(m, ix, ringY, iz)
                            .color(SCRATCH[0], SCRATCH[1], SCRATCH[2], alpha).endVertex();
                    b.vertex(m, prevIx, ringY, prevIz)
                            .color(SCRATCH[0], SCRATCH[1], SCRATCH[2], alpha).endVertex();
                }
                prevOx = ox;
                prevOz = oz;
                prevIx = ix;
                prevIz = iz;
            }
        }
    }

    // 往下沉是为了和出血的往外溅、切腹的往上冒区分开，几样同时挂着时靠运动方向认。
    // 污浊位置和下标无关，数量可以直接截。
    private static void drawOoze(BufferBuilder b, Matrix4f m,
                                 float cx, float cyFoot, float cz,
                                 float width, float height,
                                 float time, int seedId, float detail) {
        float startHeight = height * OOZE_START_HEIGHT_FACTOR;

        int count = VisualLod.scale(OOZE_COUNT, detail);

        for (int i = 0; i < count; i++) {
            long s = seedFor(seedId, i + 600);
            float phase = rngFloat(s);
            s = rngNext(s);
            float ang = rngFloat(s) * TAU;
            s = rngNext(s);
            float radFactor = 0.35f + 0.65f * rngFloat(s);
            s = rngNext(s);
            float lenRand = 0.7f + 0.6f * rngFloat(s);

            float t = frac(time * OOZE_FALL_SPEED + phase);

            float px = cx + (float) Math.cos(ang) * width * 0.38f * radFactor;
            float pz = cz + (float) Math.sin(ang) * width * 0.38f * radFactor;

            float headY = cyFoot + startHeight * (1f - t);
            float tailY = headY + height * 0.16f * lenRand;

            float alpha = OOZE_BASE_ALPHA * (1f - smoothstep(0.72f, 1f, t)) * smoothstep(0f, 0.08f, t);
            if (alpha <= 0.01f) {
                continue;
            }

            verticalLine(b, m, px, pz, tailY, headY, OOZE_HALF_WIDTH,
                    C_OMEN_BLACK, alpha * 0.4f, C_OOZE_HEAD, alpha);
        }
    }

    private static void drawBlightPool(BufferBuilder b, Matrix4f m,
                                       float cx, float cy, float cz, float width,
                                       float time, int seedId, float detail) {
        float breath = 0.88f + 0.12f * Mth.sin(time * 0.75f + seedId * 0.45f);
        float radius = width * POOL_RADIUS_FACTOR * breath;
        VisualColor.lerpInto(SCRATCH, OMEN_BLACK, OMEN_RUST,
                0.18f + 0.12f * Mth.sin(time * 0.6f + seedId));
        int segments = VisualLod.scaleSegments(POOL_SEGMENTS, POOL_SEGMENTS_MIN, detail);
        drawDisc(b, m, cx, cy, cz, radius, segments,
                SCRATCH[0], SCRATCH[1], SCRATCH[2], POOL_BASE_ALPHA * breath);
    }

    // 单面就够：污浊贴身又多，做成双面会糊成一团。
    // 同时读 colTop 和 colBottom，两个不能是同一个可写缓冲。
    private static void verticalLine(BufferBuilder b, Matrix4f m,
                                     float x, float z, float yTop, float yBottom,
                                     float hw, float[] colTop, float alphaTop,
                                     float[] colBottom, float alphaBottom) {
        if (yTop <= yBottom) {
            return;
        }
        b.vertex(m, x - hw, yTop, z).color(colTop[0], colTop[1], colTop[2], alphaTop).endVertex();
        b.vertex(m, x + hw, yTop, z).color(colTop[0], colTop[1], colTop[2], alphaTop).endVertex();
        b.vertex(m, x + hw, yBottom, z).color(colBottom[0], colBottom[1], colBottom[2], alphaBottom).endVertex();

        b.vertex(m, x - hw, yTop, z).color(colTop[0], colTop[1], colTop[2], alphaTop).endVertex();
        b.vertex(m, x + hw, yBottom, z).color(colBottom[0], colBottom[1], colBottom[2], alphaBottom).endVertex();
        b.vertex(m, x - hw, yBottom, z).color(colBottom[0], colBottom[1], colBottom[2], alphaBottom).endVertex();
    }

    private static void drawDisc(BufferBuilder b, Matrix4f m,
                                 float cx, float cy, float cz, float radius, int segments,
                                 float r, float g, float bl, float centerAlpha) {
        for (int i = 0; i < segments; i++) {
            double a0 = (TAU * i) / segments;
            double a1 = (TAU * (i + 1)) / segments;
            float x0 = cx + radius * (float) Math.cos(a0);
            float z0 = cz + radius * (float) Math.sin(a0);
            float x1 = cx + radius * (float) Math.cos(a1);
            float z1 = cz + radius * (float) Math.sin(a1);
            b.vertex(m, cx, cy, cz).color(r, g, bl, centerAlpha).endVertex();
            b.vertex(m, x0, cy, z0).color(r, g, bl, 0f).endVertex();
            b.vertex(m, x1, cy, z1).color(r, g, bl, 0f).endVertex();
        }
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

    private static float frac(float x) {
        return x - (float) Math.floor(x);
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
