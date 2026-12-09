package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.client.RenderLevelStageEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.joml.Matrix4f;
import pers.roinflam.carianstyle.enchantment.combatskill.EnchantmentGravitas;
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 受压制的看 hasEffect(GRAVITAS)，施法者力场圈看 ClientSyncEffectManager 里的 GRAVITY_FIELD_SERIAL（力场开、关时主动同步），两类互不依赖。
// 重力一次给 12 格内全部生物挂上效果，同屏受压制的常常不止几个，颜色全走 C_ 常量和 SCRATCH，绘制时不分配。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class GravitasDistortionRenderer {

    // 不能大于 SharedEntityQuery.QUERY_RANGE，否则会漏掉实体
    private static final double CULL = 48.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);
    private static final float Y_OFFSET = 0.02f;
    private static final long START_MILLIS = System.currentTimeMillis();

    private static final int RING_SEGMENTS_MIN = 10;
    // 4 段还是个饱满的菱形柔光块
    private static final int DUST_SEGMENTS_MIN = 4;
    // 力场圈半径大，多边形和真圆的偏差正比于半径：20 段在 16 格半径下差约 20cm，再少就看得出棱角
    private static final int FIELD_SEGMENTS_MIN = 20;

    private static final int GRAVITY_DEEP = 0x1B1030;
    private static final int GRAVITY_MID = 0x5A3AB0;
    private static final int GRAVITY_CORE = 0xC7B4FF;

    // C_ 开头的是类加载时解包好的常量数组，只读：误当 VisualColor.*Into 的 dst 传进去，配色就永久被改掉了
    private static final float[] C_GRAVITY_DEEP = VisualColor.constant(GRAVITY_DEEP);
    private static final float[] C_GRAVITY_MID = VisualColor.constant(GRAVITY_MID);
    private static final float[] C_GRAVITY_CORE = VisualColor.constant(GRAVITY_CORE);

    // 写入后要马上用掉，不能跨调用留着；挤压环和浮尘依次调用、互不嵌套，一个缓冲够用。只在渲染线程用。
    // cagePillar 两端色传的都是只读常量，所以不经过这个缓冲，也就不用双缓冲。
    private static final float[] SCRATCH = new float[VisualColor.RGB];

    private static final int CAGE_PILLAR_COUNT = 8;
    private static final float CAGE_HEIGHT_FACTOR = 1.9f;
    private static final float CAGE_RATE = 0.35f;
    private static final float CAGE_HALF_WIDTH = 0.06f;
    private static final float CAGE_OUTER_FACTOR = 1.7f;

    private static final int SQUEEZE_RING_COUNT = 2;
    private static final int RING_SEGMENTS = 28;
    private static final float SQUEEZE_RATE = 0.5f;
    private static final float SQUEEZE_OUTER_FACTOR = 1.2f;
    private static final float RING_HALF_WIDTH = 0.05f;
    private static final float SQUEEZE_ALPHA = 0.6f;

    private static final int DUST_COUNT = 16;
    private static final float DUST_RATE = 0.4f;
    private static final float DUST_SIZE = 0.08f;
    private static final int DUST_SEGMENTS = 8;
    private static final float DUST_ALPHA = 0.65f;

    // 不能在类初始化时抄成常量：半径可配置，客户端抄到的是本地配置，服务端改成 20 这里还按 12 画，玩家会看到圈外的人被打中。
    // 每次读句柄，拿到的是登录时服务端下发的值；就一次 volatile 读，不值得再缓存。
    private static float fieldRadius() {
        return EnchantmentGravitas.FIELD_RADIUS.getInt();
    }
    private static final int FIELD_RING_SEGMENTS = 48;
    private static final float FIELD_RING_HALF_WIDTH = 0.09f;
    private static final int FIELD_FILL_SEGMENTS = 48;
    private static final float FIELD_FILL_ALPHA = 0.10f;
    private static final int FIELD_COLLAPSE_RING_COUNT = 4;
    private static final float FIELD_COLLAPSE_RATE = 0.18f;
    private static final int FIELD_PYLON_COUNT = 20;
    private static final float FIELD_PYLON_ROT_SPEED = 0.1f;
    private static final float FIELD_PYLON_HEIGHT = 1.6f;
    private static final float FIELD_APPEAR_DURATION = 0.3f;
    private static final float FIELD_FADE_DURATION = 0.35f;

    // 施法者卸载后用最后一次的坐标原地把淡出播完。只在渲染线程用。
    private static final class FieldAnimState {
        float appearTime;
        // 小于 0 表示还没开始淡出
        float fadeStart = -1f;
        // 初值 -1：frameId() 从 0 开始，刚建出来还没刷新过的不会和任何真实帧号相等
        int lastSeenFrame = -1;
        double lastX;
        double lastY;
        double lastZ;
    }

    private static final Map<Integer, FieldAnimState> FIELD_STATE = new HashMap<>();

    private GravitasDistortionRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 开关判断放在实体查询之前：放进循环里只省得掉绘制，查询和遍历照样要付
        if (!VisualToggle.isEnabled(VisualEffectType.GRAVITAS)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        // 世界不可用时清空，免得重进世界后实体 id 撞上旧状态
        if (mc.level == null || mc.player == null) {
            FIELD_STATE.clear();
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

        List<LivingEntity> candidates = SharedEntityQuery.livingEntitiesNearCamera(mc, cam);

        MobEffect gravitas = CarianStylePotion.GRAVITAS.get();

        float partial = VisualBatch.partialTick();
        float time = (System.currentTimeMillis() - START_MILLIS) / 1000f;
        // VisualBatch 在同阶段的 HIGHEST 里自增帧号，本渲染器是 NORMAL，读到的一定是本帧的值
        int frameId = VisualBatch.frameId();

        // 本帧没有受压制者也要刷新，不然刚失去同步的力场永远等不到淡出
        for (LivingEntity entity : candidates) {
            if (!ClientSyncEffectManager.shouldRenderEffect(
                    EnchantmentGravitas.GRAVITY_FIELD_SERIAL, entity.getId())) {
                continue;
            }
            int id = entity.getId();
            FieldAnimState st = FIELD_STATE.get(id);
            if (st == null) {
                st = new FieldAnimState();
                st.appearTime = time;
                FIELD_STATE.put(id, st);
            }
            st.fadeStart = -1f; // 还在激活，之前在淡出的会被救回来
            st.lastSeenFrame = frameId;
            st.lastX = entity.getX();
            st.lastY = entity.getY();
            st.lastZ = entity.getZ();
        }
        for (Map.Entry<Integer, FieldAnimState> e : FIELD_STATE.entrySet()) {
            FieldAnimState st = e.getValue();
            if (st.fadeStart < 0f && st.lastSeenFrame != frameId) {
                st.fadeStart = time;
            }
        }

        Matrix4f matrix = VisualBatch.matrix();
        float rightX = VisualBatch.rightX();
        float rightY = VisualBatch.rightY();
        float rightZ = VisualBatch.rightZ();
        float upX = VisualBatch.upX();
        float upY = VisualBatch.upY();
        float upZ = VisualBatch.upZ();

        if (gravitas != null) {
            for (LivingEntity entity : candidates) {
                if (!entity.hasEffect(gravitas)) {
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

                drawCrushingCage(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId());
                drawSqueezeRings(builder, matrix, rx, ryFoot + Y_OFFSET, rz, width, time, entity.getId(), detail);
                drawInwardDust(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(),
                        rightX, rightY, rightZ, upX, upY, upZ, detail);
            }
        }

        Iterator<Map.Entry<Integer, FieldAnimState>> fieldIt = FIELD_STATE.entrySet().iterator();
        while (fieldIt.hasNext()) {
            Map.Entry<Integer, FieldAnimState> entry = fieldIt.next();
            FieldAnimState st = entry.getValue();

            float radiusFactor;
            float animAlpha;
            if (st.fadeStart < 0f) {
                float p = clamp01((time - st.appearTime) / FIELD_APPEAR_DURATION);
                float eased = easeOutCubic(p);
                radiusFactor = eased;
                animAlpha = eased;
            } else {
                float p = clamp01((time - st.fadeStart) / FIELD_FADE_DURATION);
                if (p >= 1f) {
                    fieldIt.remove();
                    continue;
                }
                float v = 1f - p;
                radiusFactor = 0.6f + 0.4f * v;
                animAlpha = v;
            }

            Entity rawEntity = mc.level.getEntity(entry.getKey());
            double wx, wy, wz;
            if (rawEntity instanceof LivingEntity liveEntity && liveEntity.isAlive()) {
                wx = Mth.lerp((double) partial, liveEntity.xo, liveEntity.getX());
                wy = Mth.lerp((double) partial, liveEntity.yo, liveEntity.getY());
                wz = Mth.lerp((double) partial, liveEntity.zo, liveEntity.getZ());
            } else {
                wx = st.lastX;
                wy = st.lastY;
                wz = st.lastZ;
            }

            double dx = wx - cam.x;
            double dy = wy - cam.y;
            double dz = wz - cam.z;
            double distSqr = dx * dx + dy * dy + dz * dz;
            if (distSqr > CULL_SQR) {
                continue; // 保留状态，淡出照样计时
            }

            // 按到圈边界的距离取，不按到圈心：半径可能大于 VisualLod.FULL_DETAIL_RANGE，站在圈内侧边缘时按圈心算会被判成远、大幅削减，
            // 可那圈线就在脚边。同屏力场圈一般 0~2 个，开方不算什么。
            float currentRadius = fieldRadius() * radiusFactor;
            double edgeDist = Math.max(0.0, Math.sqrt(distSqr) - currentRadius);
            float detail = VisualLod.detail(edgeDist * edgeDist);
            VisualLod.countInstance();

            float rx = (float) dx;
            float ry = (float) dy + Y_OFFSET;
            float rz = (float) dz;

            drawFieldRange(builder, matrix, rx, ry, rz, time, entry.getKey(), radiusFactor, animAlpha, detail);
        }
    }

    // 不参与 LOD：8 根柱只占 96 个顶点，却是重力压制的主体，角度均布，减到 4 根就不成笼了
    private static void drawCrushingCage(BufferBuilder b, Matrix4f m,
                                         float cx, float cyFoot, float cz, float width, float height,
                                         float time, int seedId) {
        float cageHeight = height * CAGE_HEIGHT_FACTOR;
        float t = frac(time * CAGE_RATE + seedId * 0.09f);
        float outer = width * CAGE_OUTER_FACTOR;
        float radius = outer * (1f - 0.65f * easeOutCubic(t));
        float alpha = 0.5f + 0.35f * Mth.sin(t * (float) Math.PI);
        final float[] mid = C_GRAVITY_MID;
        final float[] core = C_GRAVITY_CORE;

        for (int i = 0; i < CAGE_PILLAR_COUNT; i++) {
            double ang = TAU * i / CAGE_PILLAR_COUNT + seedId * 0.2f;
            float cosA = (float) Math.cos(ang), sinA = (float) Math.sin(ang);
            float px = cx + cosA * radius;
            float pz = cz + sinA * radius;
            float topRadius = radius * 1.18f;
            float topX = cx + cosA * topRadius;
            float topZ = cz + sinA * topRadius;
            cagePillar(b, m, topX, cyFoot + cageHeight, topZ, px, cyFoot + Y_OFFSET, pz,
                    CAGE_HALF_WIDTH, mid, core, alpha);
        }
    }

    // colTop 和 colBottom 会同时读，两者不能是同一个可写缓冲；现在两处调用传的都是只读常量
    private static void cagePillar(BufferBuilder b, Matrix4f m,
                                   float x1, float y1, float z1, float x2, float y2, float z2,
                                   float hw, float[] colTop, float[] colBottom, float alpha) {
        cageQuad(b, m, x1 - hw, y1, z1, x1 + hw, y1, z1, x2 + hw, y2, z2, x2 - hw, y2, z2,
                colTop, colBottom, alpha);
        cageQuad(b, m, x1, y1, z1 - hw, x1, y1, z1 + hw, x2, y2, z2 + hw, x2, y2, z2 - hw,
                colTop, colBottom, alpha);
    }

    private static void cageQuad(BufferBuilder b, Matrix4f m,
                                 float ax, float ay, float az, float bx, float by, float bz,
                                 float cxp, float cyp, float czp, float dx, float dy, float dz,
                                 float[] colTop, float[] colBottom, float alpha) {
        float topAlpha = alpha * 0.45f;
        b.vertex(m, ax, ay, az).color(colTop[0], colTop[1], colTop[2], topAlpha).endVertex();
        b.vertex(m, bx, by, bz).color(colTop[0], colTop[1], colTop[2], topAlpha).endVertex();
        b.vertex(m, cxp, cyp, czp).color(colBottom[0], colBottom[1], colBottom[2], alpha).endVertex();

        b.vertex(m, ax, ay, az).color(colTop[0], colTop[1], colTop[2], topAlpha).endVertex();
        b.vertex(m, cxp, cyp, czp).color(colBottom[0], colBottom[1], colBottom[2], alpha).endVertex();
        b.vertex(m, dx, dy, dz).color(colBottom[0], colBottom[1], colBottom[2], alpha).endVertex();
    }

    // 环数直接截断没问题：一圈接一圈往里收、没有固定方位，少几环只是波隔得更开
    private static void drawSqueezeRings(BufferBuilder b, Matrix4f m,
                                         float cx, float cy, float cz, float width,
                                         float time, int seedId, float detail) {
        float outer = width * SQUEEZE_OUTER_FACTOR;
        int count = VisualLod.scale(SQUEEZE_RING_COUNT, detail);
        int segments = VisualLod.scaleSegments(RING_SEGMENTS, RING_SEGMENTS_MIN, detail);

        for (int i = 0; i < count; i++) {
            float phase = (float) i / count;
            float t = frac(time * SQUEEZE_RATE + phase + seedId * 0.07f);
            float radius = outer * (1f - easeOutCubic(t));
            if (radius <= 0.06f) {
                continue;
            }
            float alpha = SQUEEZE_ALPHA * (1f - t) * smoothstep(0f, 0.15f, t);
            VisualColor.lerpInto(SCRATCH, GRAVITY_MID, GRAVITY_CORE, 1f - t);
            ring(b, m, cx, cy, cz, radius, segments, RING_HALF_WIDTH, SCRATCH, alpha);
        }
    }

    private static void drawInwardDust(BufferBuilder b, Matrix4f m,
                                       float cx, float cyFoot, float cz, float width, float height,
                                       float time, int seedId,
                                       float rightX, float rightY, float rightZ,
                                       float upX, float upY, float upZ, float detail) {
        float outerRadius = width * 1.4f;
        float riseSpan = height * 0.6f;
        int count = VisualLod.scale(DUST_COUNT, detail);
        int segments = VisualLod.scaleSegments(DUST_SEGMENTS, DUST_SEGMENTS_MIN, detail);

        for (int i = 0; i < count; i++) {
            long s = seedFor(seedId, i);
            float phase = rngFloat(s);
            s = rngNext(s);
            float ang = rngFloat(s) * TAU;
            s = rngNext(s);
            float heightRand = rngFloat(s);
            s = rngNext(s);
            float sizeRand = 0.7f + 0.6f * rngFloat(s);

            float t = frac(time * DUST_RATE + phase);
            float radius = outerRadius * (1f - t);
            float px = cx + (float) Math.cos(ang) * radius;
            float pz = cz + (float) Math.sin(ang) * radius;
            float py = cyFoot + riseSpan * heightRand * (1f - t) + Y_OFFSET;

            float alpha = DUST_ALPHA * (1f - smoothstep(0.7f, 1f, t)) * smoothstep(0f, 0.1f, t);
            if (alpha <= 0.01f) {
                continue;
            }

            VisualColor.lerpInto(SCRATCH, GRAVITY_DEEP, GRAVITY_CORE, 1f - t);
            float size = DUST_SIZE * sizeRand;

            emitSoftMote(b, m, px, py, pz, size,
                    SCRATCH[0], SCRATCH[1], SCRATCH[2], alpha,
                    rightX, rightY, rightZ, upX, upY, upZ, segments);
        }
    }

    private static void drawFieldRange(BufferBuilder b, Matrix4f m,
                                       float cx, float cy, float cz,
                                       float time, int seedId, float radiusFactor, float animAlpha,
                                       float detail) {
        if (animAlpha <= 0.01f || radiusFactor <= 0.02f) {
            return;
        }
        float radius = fieldRadius() * radiusFactor;
        final float[] deep = C_GRAVITY_DEEP;
        final float[] mid = C_GRAVITY_MID;
        final float[] core = C_GRAVITY_CORE;

        int fillSegments = VisualLod.scaleSegments(FIELD_FILL_SEGMENTS, FIELD_SEGMENTS_MIN, detail);
        int ringSegments = VisualLod.scaleSegments(FIELD_RING_SEGMENTS, FIELD_SEGMENTS_MIN, detail);

        // 不加底色的话，大半径的环单独看太不明显
        float fillBreath = 0.85f + 0.15f * Mth.sin(time * 0.7f + seedId * 0.3f);
        disc(b, m, cx, cy, cz, radius, fillSegments, deep, FIELD_FILL_ALPHA * fillBreath * animAlpha);

        float breath = 0.8f + 0.2f * Mth.sin(time * 1.0f + seedId * 0.4f);
        ring(b, m, cx, cy, cz, radius, ringSegments, FIELD_RING_HALF_WIDTH, mid,
                0.7f * breath * animAlpha);
        ring(b, m, cx, cy, cz, radius, ringSegments, FIELD_RING_HALF_WIDTH * 3.2f, core,
                0.24f * breath * animAlpha);

        // 没有固定方位，数量直接截断，同挤压环
        int collapseCount = VisualLod.scale(FIELD_COLLAPSE_RING_COUNT, detail);
        for (int i = 0; i < collapseCount; i++) {
            float phase = (float) i / collapseCount;
            float t = frac(time * FIELD_COLLAPSE_RATE + phase + seedId * 0.09f);
            float collapseRadius = radius * (1f - t);
            if (collapseRadius <= 0.3f) {
                continue;
            }
            float alpha = 0.5f * (1f - t) * smoothstep(0f, 0.1f, t) * animAlpha;
            ring(b, m, cx, cy, cz, collapseRadius, ringSegments, FIELD_RING_HALF_WIDTH * 0.75f,
                    core, alpha);
        }

        // 按步长抽，不能截断，截断就只剩一段弧上有柱子
        float rot = time * FIELD_PYLON_ROT_SPEED + seedId * 0.2f;
        int drawnPylons = VisualLod.scale(FIELD_PYLON_COUNT, detail);
        int pylonStep = Math.max(1, FIELD_PYLON_COUNT / drawnPylons);
        for (int i = 0; i < FIELD_PYLON_COUNT; i += pylonStep) {
            double ang = rot + TAU * i / FIELD_PYLON_COUNT;
            float px = cx + (float) Math.cos(ang) * radius;
            float pz = cz + (float) Math.sin(ang) * radius;
            float bob = 0.5f + 0.5f * Mth.sin(time * 1.6f + i * 0.9f + seedId);
            float h = FIELD_PYLON_HEIGHT * (0.45f + 0.65f * bob);
            float alpha = (0.5f + 0.3f * bob) * animAlpha;
            cagePillar(b, m, px, cy + h, pz, px, cy, pz, FIELD_RING_HALF_WIDTH, core, mid, alpha);
        }
    }

    private static void disc(BufferBuilder b, Matrix4f m,
                             float cx, float cy, float cz, float radius, int segments,
                             float[] col, float centerAlpha) {
        for (int i = 0; i < segments; i++) {
            double a0 = (TAU * i) / segments;
            double a1 = (TAU * (i + 1)) / segments;
            float x0 = cx + radius * (float) Math.cos(a0);
            float z0 = cz + radius * (float) Math.sin(a0);
            float x1 = cx + radius * (float) Math.cos(a1);
            float z1 = cz + radius * (float) Math.sin(a1);
            b.vertex(m, cx, cy, cz).color(col[0], col[1], col[2], centerAlpha).endVertex();
            b.vertex(m, x0, cy, z0).color(col[0], col[1], col[2], centerAlpha * 0.4f).endVertex();
            b.vertex(m, x1, cy, z1).color(col[0], col[1], col[2], centerAlpha * 0.4f).endVertex();
        }
    }

    private static void ring(BufferBuilder b, Matrix4f m,
                             float cx, float cy, float cz, float radius, int segments,
                             float halfWidth, float[] col, float alpha) {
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

            b.vertex(m, ox0, cy, oz0).color(col[0], col[1], col[2], alpha).endVertex();
            b.vertex(m, ox1, cy, oz1).color(col[0], col[1], col[2], alpha).endVertex();
            b.vertex(m, ix1, cy, iz1).color(col[0], col[1], col[2], alpha).endVertex();

            b.vertex(m, ox0, cy, oz0).color(col[0], col[1], col[2], alpha).endVertex();
            b.vertex(m, ix1, cy, iz1).color(col[0], col[1], col[2], alpha).endVertex();
            b.vertex(m, ix0, cy, iz0).color(col[0], col[1], col[2], alpha).endVertex();
        }
    }

    private static void emitSoftMote(BufferBuilder b, Matrix4f m,
                                     float cx, float cy, float cz, float size,
                                     float r, float g, float bl, float alpha,
                                     float rightX, float rightY, float rightZ,
                                     float upX, float upY, float upZ, int segments) {
        float pex = 0f, pey = 0f, pez = 0f;
        for (int i = 0; i <= segments; i++) {
            float ang = TAU * i / segments;
            float ca = (float) Math.cos(ang) * size;
            float sa = (float) Math.sin(ang) * size;
            float ex = cx + rightX * ca + upX * sa;
            float ey = cy + rightY * ca + upY * sa;
            float ez = cz + rightZ * ca + upZ * sa;
            if (i > 0) {
                b.vertex(m, cx, cy, cz).color(r, g, bl, alpha).endVertex();
                b.vertex(m, pex, pey, pez).color(r, g, bl, 0f).endVertex();
                b.vertex(m, ex, ey, ez).color(r, g, bl, 0f).endVertex();
            }
            pex = ex;
            pey = ey;
            pez = ez;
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

    private static float easeOutCubic(float t) {
        float inv = 1f - t;
        return 1f - inv * inv * inv;
    }

    private static float smoothstep(float e0, float e1, float x) {
        if (e1 <= e0) {
            return x < e0 ? 0f : 1f;
        }
        float t = (x - e0) / (e1 - e0);
        if (t < 0f) {
            t = 0f;
        } else if (t > 1f) {
            t = 1f;
        }
        return t * t * (3f - 2f * t);
    }

    private static float clamp01(float v) {
        if (v < 0f) {
            return 0f;
        }
        return Math.min(v, 1f);
    }
}
