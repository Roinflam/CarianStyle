package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.client.RenderLevelStageEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.joml.Matrix4f;
import pers.roinflam.carianstyle.enchantment.recollect.EnchantmentTimeReversal;
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 环向内收、指针逆时针、碎片完全静止，是全模组唯一反着走的演出，静止本身就是「时间停住」的信号。
// 走持续状态同步（TIME_REVERSAL_SERIAL）不发定点特效包：这 100 tick 里人会被击退、会跑位，定点演出会被甩在原地。
// 同步只有有和没有，展开和收束靠 STATE 的时间戳在客户端驱动；服务端在治疗结算同一帧移除序列号，碎片回吸那一刻正是无敌结束的时刻。
// 同屏最多一两个也要 countInstance()，少登记一个 crowdFactor 就会被高估。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class TimeReversalRenderer {

    /** 距离裁剪（格）。必须 ≤ {@link SharedEntityQuery#QUERY_RANGE}，否则会漏掉实体。 */
    private static final double CULL = 48.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);
    private static final float Y_OFFSET = 0.02f;

    // 用差值再转 float：currentTimeMillis() / 1000f 约 1.7e9，超出 float 精度，逐帧算出来一样，动画不动
    private static final long START_MILLIS = System.currentTimeMillis();

    private static final float APPEAR_SECONDS = 0.45f;
    private static final float FADE_SECONDS = 0.6f;

    // 比黄金树的 0xFFC23A 暗且偏灰，读作古旧钟表而不是神圣光辉
    private static final int TIME_GOLD = 0xD8B45A;
    private static final int TIME_PALE = 0xF2EEE0;
    private static final int TIME_DEEP = 0x5A4420;

    // 只读，别当 VisualColor.*Into 的 dst 传：Java 没有不可变数组，写进去就永久污染这个配色
    private static final float[] C_GOLD = VisualColor.constant(TIME_GOLD);
    private static final float[] C_PALE = VisualColor.constant(TIME_PALE);
    private static final float[] C_DEEP = VisualColor.constant(TIME_DEEP);

    private static final float DIAL_RADIUS_FACTOR = 1.5f;
    private static final int DIAL_SEGMENTS = 32;
    private static final int DIAL_SEGMENTS_MIN = 12;
    private static final float DIAL_RING_HALF = 0.05f;
    private static final int DIAL_TICK_COUNT = 12;
    private static final float DIAL_TICK_RATIO = 0.16f;
    private static final float HAND_LENGTH_RATIO = 0.82f;
    // 负值是逆时针；-TAU / 5 让指针在 5 秒逆转里正好逆走一圈，看指针就能估出还剩多久
    private static final float HAND_SPEED = -TAU / 5f;
    private static final float DIAL_ALPHA = 0.72f;

    private static final int RING_COUNT = 3;
    private static final float RING_PER_SECOND = 0.55f;
    private static final float RING_RADIUS_FACTOR = 2.0f;
    private static final float RING_HALF = 0.045f;
    private static final float RING_ALPHA = 0.6f;

    private static final int SHARD_COUNT = 14;
    private static final float SHARD_RADIUS_FACTOR = 1.15f;
    private static final float SHARD_HEIGHT_FACTOR = 1.5f;
    private static final float SHARD_SIZE = 0.075f;
    private static final float SHARD_ALPHA = 0.85f;
    private static final float SHARD_KEEP_THRESHOLD = 0.35f;

    private static final Map<Integer, FadeState> STATE = new HashMap<>();

    // 实体可能在收束期间被卸载（切区块、跨维度），记下最后的位置和尺寸才能在原地把收束播完
    private static final class FadeState {
        float appearTime;
        float fadeStart = -1f;
        int lastSeenFrame = -1;
        double lastX;
        double lastY;
        double lastZ;
        float width = 0.6f;
        float height = 1.8f;
    }

    private TimeReversalRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 开关要在实体查询之前查，放进循环里就只省了绘制，SharedEntityQuery 和遍历的开销照付
        if (!VisualToggle.isEnabled(VisualEffectType.TIME_REVERSAL)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        // 离开世界的清理必须在取共享缓冲之前：那一帧批次本就不会开启，
        // 若排在判空之后，收束状态会残留到下次进入世界，与新分配的实体 id 撞号后闪出错误画面
        if (mc.level == null || mc.player == null) {
            STATE.clear();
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
        float partial = VisualBatch.partialTick();
        float time = (System.currentTimeMillis() - START_MILLIS) / 1000f;
        int frameId = VisualBatch.frameId();

        List<LivingEntity> candidates = SharedEntityQuery.livingEntitiesNearCamera(mc, cam);
        for (LivingEntity entity : candidates) {
            if (!ClientSyncEffectManager.shouldRenderEffect(
                    EnchantmentTimeReversal.TIME_REVERSAL_SERIAL, entity.getId())) {
                continue;
            }
            int id = entity.getId();
            FadeState st = STATE.get(id);
            if (st == null) {
                st = new FadeState();
                st.appearTime = time;
                STATE.put(id, st);
            }
            st.fadeStart = -1f;
            st.lastSeenFrame = frameId;
            st.lastX = Mth.lerp((double) partial, entity.xo, entity.getX());
            st.lastY = Mth.lerp((double) partial, entity.yo, entity.getY());
            st.lastZ = Mth.lerp((double) partial, entity.zo, entity.getZ());
            st.width = entity.getBbWidth();
            st.height = entity.getBbHeight();
        }

        for (Map.Entry<Integer, FadeState> e : STATE.entrySet()) {
            FadeState st = e.getValue();
            if (st.fadeStart < 0f && st.lastSeenFrame != frameId) {
                st.fadeStart = time;
            }
        }

        Iterator<Map.Entry<Integer, FadeState>> it = STATE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, FadeState> entry = it.next();
            FadeState st = entry.getValue();

            float appear;
            float collapse;
            float alpha;
            if (st.fadeStart < 0f) {
                appear = easeOutCubic(clamp01((time - st.appearTime) / APPEAR_SECONDS));
                collapse = 0f;
                alpha = appear;
            } else {
                float p = clamp01((time - st.fadeStart) / FADE_SECONDS);
                if (p >= 1f) {
                    it.remove();
                    continue;
                }
                appear = 1f;
                collapse = easeOutCubic(p);
                alpha = 1f - p;
            }
            if (alpha <= 0.01f) {
                continue;
            }

            double wx = st.lastX;
            double wy = st.lastY;
            double wz = st.lastZ;
            Entity bound = mc.level.getEntity(entry.getKey());
            if (bound != null && bound.isAlive()) {
                wx = Mth.lerp((double) partial, bound.xo, bound.getX());
                wy = Mth.lerp((double) partial, bound.yo, bound.getY());
                wz = Mth.lerp((double) partial, bound.zo, bound.getZ());
                st.lastX = wx;
                st.lastY = wy;
                st.lastZ = wz;
            }

            double dx = wx - cam.x;
            double dy = wy - cam.y;
            double dz = wz - cam.z;
            double distSqr = dx * dx + dy * dy + dz * dz;
            if (distSqr > CULL_SQR) {
                continue; // 太远：本帧不画，但收束计时继续
            }

            float detail = VisualLod.detail(distSqr);
            VisualLod.countInstance();

            float rx = (float) dx;
            float ryFoot = (float) dy;
            float rz = (float) dz;
            int seedId = entry.getKey();

            drawDial(builder, matrix, rx, ryFoot + Y_OFFSET, rz, st.width, time, appear, alpha, detail);
            drawContractingRings(builder, matrix, rx, ryFoot + Y_OFFSET, rz, st.width,
                    time, seedId, appear, alpha, detail);
            if (VisualLod.keepLayer(detail, SHARD_KEEP_THRESHOLD)) {
                drawFrozenShards(builder, matrix, rx, ryFoot, rz, st.width, st.height,
                        seedId, appear, collapse, alpha, detail);
            }
            if (collapse > 0f) {
                drawCollapseBurst(builder, matrix, rx, ryFoot + Y_OFFSET, rz, st.width, collapse, detail);
            }
        }
    }

    // 12 个刻度和指针不参与削减：12 是钟面固有的，抽掉几个就不像钟了，合计也才 78 个顶点
    private static void drawDial(BufferBuilder b, Matrix4f m,
                                 float cx, float cy, float cz, float width,
                                 float time, float appear, float alpha, float detail) {
        float radius = width * DIAL_RADIUS_FACTOR * appear;
        if (radius <= 0.05f) {
            return;
        }
        int segments = VisualLod.scaleSegments(DIAL_SEGMENTS, DIAL_SEGMENTS_MIN, detail);
        float a = DIAL_ALPHA * alpha;

        disc(b, m, cx, cy, cz, radius, segments, C_DEEP, 0.1f * alpha);
        ring(b, m, cx, cy, cz, radius, segments, DIAL_RING_HALF, C_GOLD, a);
        ring(b, m, cx, cy, cz, radius * 0.78f, segments, DIAL_RING_HALF * 0.7f, C_DEEP, a * 0.8f);

        float tickOuter = radius * 0.97f;
        for (int i = 0; i < DIAL_TICK_COUNT; i++) {
            float ang = TAU * i / DIAL_TICK_COUNT;
            boolean quarter = (i % 3 == 0);
            float len = radius * DIAL_TICK_RATIO * (quarter ? 1.6f : 1f);
            float ca = Mth.cos(ang);
            float sa = Mth.sin(ang);
            line(b, m,
                    cx + ca * (tickOuter - len), cz + sa * (tickOuter - len),
                    cx + ca * tickOuter, cz + sa * tickOuter,
                    cy, DIAL_RING_HALF * (quarter ? 1.1f : 0.7f),
                    C_GOLD, a * (quarter ? 1f : 0.65f), a * (quarter ? 1f : 0.65f));
        }

        float handAng = time * HAND_SPEED;
        float hx = cx + Mth.cos(handAng) * radius * HAND_LENGTH_RATIO;
        float hz = cz + Mth.sin(handAng) * radius * HAND_LENGTH_RATIO;
        line(b, m, cx, cz, hx, hz, cy, DIAL_RING_HALF * 1.3f, C_PALE, a, a * 0.3f);
        spark(b, m, cx, cz, cy, radius * 0.07f + 0.04f, C_PALE, a);
    }

    // 相位按 i / count 均布，减环数只是波与波隔得更开，环没有固定方位，不用按步长抽
    private static void drawContractingRings(BufferBuilder b, Matrix4f m,
                                             float cx, float cy, float cz, float width,
                                             float time, int seedId,
                                             float appear, float alpha, float detail) {
        int count = VisualLod.scale(RING_COUNT, detail);
        int segments = VisualLod.scaleSegments(DIAL_SEGMENTS, DIAL_SEGMENTS_MIN, detail);
        float maxRadius = width * RING_RADIUS_FACTOR * appear;

        for (int i = 0; i < count; i++) {
            float phase = (float) i / count;
            float t = frac(time * RING_PER_SECOND + phase + seedId * 0.07f);
            float radius = maxRadius * (1f - easeOutCubic(t));
            if (radius <= 0.15f) {
                continue;
            }
            float a = RING_ALPHA * alpha * smoothstep(0f, 0.12f, t) * (1f - smoothstep(0.85f, 1f, t));
            if (a <= 0.01f) {
                continue;
            }
            ring(b, m, cx, cy, cz, radius, segments, RING_HALF, C_GOLD, a);
        }
    }

    // 位置只由种子决定、不随时间动，满屏粒子都在动时这一点最显眼；只有收束阶段沿径向回吸。
    // 角度和下标无关，按细节截掉尾部时剩下碎片的位置不变。
    private static void drawFrozenShards(BufferBuilder b, Matrix4f m,
                                         float cx, float cyFoot, float cz,
                                         float width, float height, int seedId,
                                         float appear, float collapse, float alpha, float detail) {
        int count = VisualLod.scale(SHARD_COUNT, detail);
        float radius = width * SHARD_RADIUS_FACTOR;

        for (int i = 0; i < count; i++) {
            long s = seedFor(seedId, i);
            float ang = rngFloat(s) * TAU;
            s = rngNext(s);
            float radFactor = 0.45f + 0.55f * rngFloat(s);
            s = rngNext(s);
            float heightFrac = 0.12f + 0.85f * rngFloat(s);
            s = rngNext(s);
            float sizeRand = 0.65f + 0.7f * rngFloat(s);

            float radialScale = appear * (1f - collapse * 0.92f);
            float curRad = radius * radFactor * radialScale;
            float px = cx + Mth.cos(ang) * curRad;
            float pz = cz + Mth.sin(ang) * curRad;
            float py = cyFoot + height * heightFrac * (1f - collapse * 0.35f);

            float size = SHARD_SIZE * sizeRand * (1f + collapse * 1.4f);
            float a = SHARD_ALPHA * alpha;
            float[] col = (i % 3 == 0) ? C_PALE : C_GOLD;

            billboardDiamond(b, m, px, py, pz, size, col, a);
        }
    }

    private static void drawCollapseBurst(BufferBuilder b, Matrix4f m,
                                          float cx, float cy, float cz, float width,
                                          float collapse, float detail) {
        int segments = VisualLod.scaleSegments(DIAL_SEGMENTS, DIAL_SEGMENTS_MIN, detail);
        float fade = 1f - collapse;
        float radius = width * 2.6f * easeOutCubic(collapse);
        if (radius > 0.1f) {
            ring(b, m, cx, cy, cz, radius, segments, DIAL_RING_HALF * 1.4f, C_PALE, 0.75f * fade);
            ring(b, m, cx, cy, cz, radius * 0.72f, segments, DIAL_RING_HALF, C_GOLD, 0.45f * fade);
        }
        if (collapse < 0.35f) {
            float flash = 1f - collapse / 0.35f;
            disc(b, m, cx, cy, cz, width * 1.1f, segments, C_PALE, 0.55f * flash);
        }
    }

    private static void disc(BufferBuilder b, Matrix4f m,
                             float cx, float cy, float cz, float radius, int segments,
                             float[] col, float centerAlpha) {
        if (centerAlpha <= 0.004f || radius <= 1.0e-4f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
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

    private static void line(BufferBuilder b, Matrix4f m,
                             float x1, float z1, float x2, float z2, float y,
                             float hw, float[] col, float a1, float a2) {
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

    // 碎片悬在半空，要从任意角度都看得见，所以用面向相机的菱形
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
