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
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;
import pers.roinflam.carianstyle.network.HemorrhageSyncHandler;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import javax.annotation.Nullable;
import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 出血判定两条都要：hasEffect 管玩家自己，和观察者开始追踪之前就带着出血的实体；
// 战斗中途才挂上的出血，原版不会同步给已经在追踪的观察者，hasEffect 一直是 false，要靠 ClientSyncEffectManager 那条（见 HemorrhageSyncHandler）。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class HemorrhageBloodRenderer {

    // 不能大于 SharedEntityQuery.QUERY_RANGE，不然会漏实体
    private static final double CULL = 48.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);
    private static final float Y_OFFSET = 0.02f;
    private static final int DROP_SEGMENTS = 8;
    private static final long START_MILLIS = System.currentTimeMillis();

    private static final int DROP_SEGMENTS_MIN = 4;
    private static final int POOL_SEGMENTS_MIN = 8;
    private static final int FLASH_SEGMENTS_MIN = 8;
    private static final float POOL_OUTER_KEEP_THRESHOLD = 0.55f;
    private static final float MIST_KEEP_THRESHOLD = 0.5f;

    private static final int BLOOD_BRIGHT = 0xE0202F;
    private static final int BLOOD_HOT = 0xFF6070;
    private static final int BLOOD_FLASH = 0xFF8090;
    private static final int BLOOD_MID = 0x8A0F18;
    private static final int BLOOD_DARK = 0x3A0508;

    // C_ 开头的是类加载时解包好的常量数组，只读：当 VisualColor.*Into 的 dst 传进去会永久污染这个配色
    private static final float[] C_BLOOD_HOT = VisualColor.constant(BLOOD_HOT);
    private static final float[] C_BLOOD_FLASH = VisualColor.constant(BLOOD_FLASH);
    private static final float[] C_BLOOD_MID = VisualColor.constant(BLOOD_MID);
    private static final float[] C_BLOOD_DARK = VisualColor.constant(BLOOD_DARK);

    // 血滴、血雾的颜色随飞行进度和脉冲相位变，没法预解包。写进去马上由 emitSoftDrop 取走，不跨调用留；
    // 要同时拿两个动态色（比如两端异色的线段）就另加一个缓冲，不然后写的会覆盖先写的。
    private static final float[] SCRATCH_COLOR = new float[VisualColor.RGB];

    private static final int POOL_LAYERS = 2;
    private static final int POOL_SEGMENTS = 20;
    private static final float POOL_RADIUS_BASE = 1.05f;
    private static final float POOL_RADIUS_STEP = 0.5f;
    private static final float POOL_BASE_ALPHA = 0.6f;

    private static final int BASE_DROPLETS = 26;
    private static final float DROPLET_RATE = 0.6f;
    private static final float DROPLET_SIZE = 0.18f;
    private static final float LAUNCH_HEIGHT_FACTOR = 0.55f;
    private static final float LAUNCH_SPEED_BASE = 1.05f;
    private static final float LAUNCH_VY = 2.4f;
    private static final float GRAVITY = 2.4f;

    private static final float PULSE_PERIOD = 1.0f;
    private static final float PULSE_WINDOW = 0.4f;
    private static final int PULSE_EXTRA_DROPLETS = 18;
    private static final float PULSE_SIZE_MULT = 2.4f;
    private static final int PULSE_RAY_COUNT = 14;

    private static final int MIST_COUNT = 7;
    private static final float MIST_SIZE_FACTOR = 0.32f;
    private static final float MIST_BASE_ALPHA = 0.4f;

    private static final int DRIP_COUNT = 6;
    private static final float DRIP_RATE = 0.35f;
    private static final float DRIP_HALF_WIDTH = 0.03f;

    private HemorrhageBloodRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 放在任何实体查询和几何计算之前，放进循环里就只省掉了绘制
        if (!VisualToggle.isEnabled(VisualEffectType.HEMORRHAGE)) {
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

        MobEffect hemorrhage = CarianStylePotion.HEMORRHAGE.get();

        Matrix4f matrix = VisualBatch.matrix();
        float rightX = VisualBatch.rightX();
        float rightY = VisualBatch.rightY();
        float rightZ = VisualBatch.rightZ();
        float upX = VisualBatch.upX();
        float upY = VisualBatch.upY();
        float upZ = VisualBatch.upZ();

        float partial = VisualBatch.partialTick();
        float time = (System.currentTimeMillis() - START_MILLIS) / 1000f;

        for (LivingEntity entity : candidates) {
            if (!hasHemorrhage(entity, hemorrhage)) {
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

            drawBloodPool(builder, matrix, rx, ryFoot + Y_OFFSET, rz, width, time, entity.getId(), detail);
            drawDroplets(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(),
                    rightX, rightY, rightZ, upX, upY, upZ, detail);
            drawDrips(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(), detail);
            drawBurstRays(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(), detail);
            if (VisualLod.keepLayer(detail, MIST_KEEP_THRESHOLD)) {
                drawBloodMist(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(),
                        rightX, rightY, rightZ, upX, upY, upZ, detail);
            }
        }
    }

    private static boolean hasHemorrhage(LivingEntity entity, @Nullable MobEffect hemorrhage) {
        if (hemorrhage != null && entity.hasEffect(hemorrhage)) {
            return true;
        }
        return ClientSyncEffectManager.shouldRenderEffect(
                HemorrhageSyncHandler.HEMORRHAGE_SERIAL, entity.getId());
    }

    private static void drawBloodPool(BufferBuilder b, Matrix4f m,
                                      float cx, float cy, float cz, float width,
                                      float time, int seedId, float detail) {
        float breath = 0.9f + 0.1f * Mth.sin(time * 1.1f + seedId * 0.4f);
        int segments = VisualLod.scaleSegments(POOL_SEGMENTS, POOL_SEGMENTS_MIN, detail);
        int layers = VisualLod.keepLayer(detail, POOL_OUTER_KEEP_THRESHOLD) ? POOL_LAYERS : 1;
        for (int layer = 0; layer < layers; layer++) {
            float radius = width * (POOL_RADIUS_BASE + layer * POOL_RADIUS_STEP) * breath;
            float centerAlpha = POOL_BASE_ALPHA - layer * 0.14f;
            if (centerAlpha <= 0f || radius <= 0.05f) {
                continue;
            }
            float[] c = layer == 0 ? C_BLOOD_DARK : C_BLOOD_MID;
            drawDisc(b, m, cx, cy, cz, radius, segments, c[0], c[1], c[2], centerAlpha);
        }
    }

    private static void drawDroplets(BufferBuilder b, Matrix4f m,
                                     float cx, float cyFoot, float cz, float width, float height,
                                     float time, int seedId,
                                     float rightX, float rightY, float rightZ,
                                     float upX, float upY, float upZ, float detail) {
        float launchY = cyFoot + height * LAUNCH_HEIGHT_FACTOR;

        float pulsePhase = frac(time / PULSE_PERIOD + seedId * 0.13f);
        boolean pulseActive = pulsePhase < PULSE_WINDOW;

        // 基础和脉冲分开缩放：脉冲血滴用另一套种子和尺寸倍率，按总数截断会把整批脉冲血滴切没
        int baseCount = VisualLod.scale(BASE_DROPLETS, detail);
        int pulseCount = pulseActive ? VisualLod.scale(PULSE_EXTRA_DROPLETS, detail) : 0;
        int dropSegments = VisualLod.scaleSegments(DROP_SEGMENTS, DROP_SEGMENTS_MIN, detail);

        int count = baseCount + pulseCount;
        for (int i = 0; i < count; i++) {
            boolean isPulseDroplet = i >= baseCount;
            // 种子用全细节时的下标，缩放前后同一颗血滴轨迹不变，走近时是多出几颗而不是整片重排
            int seedIndex = isPulseDroplet ? (i - baseCount + BASE_DROPLETS) : i;
            long s = seedFor(seedId, isPulseDroplet ? (seedIndex + 500) : seedIndex);
            float phase = rngFloat(s);
            s = rngNext(s);
            float ang = rngFloat(s) * TAU;
            s = rngNext(s);
            float speedRand = 0.6f + 0.8f * rngFloat(s);
            s = rngNext(s);
            float sizeRand = 0.7f + 0.6f * rngFloat(s);

            float rate = isPulseDroplet ? DROPLET_RATE * 1.4f : DROPLET_RATE;
            float t = frac(time * rate + phase);

            float speed = LAUNCH_SPEED_BASE * speedRand;
            float horizontal = speed * t;
            float vertical = LAUNCH_VY * t - GRAVITY * t * t;

            float px = cx + (float) Math.cos(ang) * horizontal;
            float pz = cz + (float) Math.sin(ang) * horizontal;
            float py = launchY + vertical;
            if (py < cyFoot) {
                py = cyFoot;
            }

            float alpha = (1f - t) * (isPulseDroplet ? 1.0f : 0.85f);
            if (t < 0.08f) {
                alpha *= t / 0.08f;
            }
            if (alpha <= 0.01f) {
                continue;
            }

            VisualColor.lerpInto(SCRATCH_COLOR, BLOOD_BRIGHT, BLOOD_DARK, t);
            float size = DROPLET_SIZE * sizeRand * (isPulseDroplet ? PULSE_SIZE_MULT : 1f);

            emitSoftDrop(b, m, px, py + Y_OFFSET, pz, size,
                    SCRATCH_COLOR[0], SCRATCH_COLOR[1], SCRATCH_COLOR[2], alpha,
                    rightX, rightY, rightZ, upX, upY, upZ, dropSegments);
        }
    }

    private static void drawBurstRays(BufferBuilder b, Matrix4f m,
                                      float cx, float cyFoot, float cz, float width, float height,
                                      float time, int seedId, float detail) {
        float pulsePhase = frac(time / PULSE_PERIOD + seedId * 0.13f);
        if (pulsePhase >= PULSE_WINDOW) {
            return;
        }
        float p = pulsePhase / PULSE_WINDOW;
        float chestY = cyFoot + height * LAUNCH_HEIGHT_FACTOR;
        float len = width * 2.6f * easeOutCubic(Math.min(1f, p * 2.2f));
        float alpha = (1f - p) * 0.85f;
        float hw = Math.max(0.05f, width * 0.035f);

        // 不能只画前 N 条：射线按角度顺序排，截断后只剩一段弧、变成朝一边喷，所以按步长在整圈上抽
        int rayCount = VisualLod.scale(PULSE_RAY_COUNT, detail);
        int rayStep = Math.max(1, PULSE_RAY_COUNT / rayCount);
        for (int i = 0; i < PULSE_RAY_COUNT; i += rayStep) {
            long s = seedFor(seedId, i + 900);
            float ang = i * (TAU / PULSE_RAY_COUNT) + rngFloat(s) * 0.35f;
            float ox = cx + (float) Math.cos(ang) * len;
            float oz = cz + (float) Math.sin(ang) * len;
            rayLine(b, m, cx, cz, chestY, ox, oz, chestY - len * 0.2f, hw,
                    C_BLOOD_HOT, C_BLOOD_DARK, alpha);
        }

        if (p < 0.3f) {
            float flash = (0.3f - p) / 0.3f;
            drawDisc(b, m, cx, cyFoot + Y_OFFSET, cz, width * 1.6f * (0.4f + flash),
                    VisualLod.scaleSegments(16, FLASH_SEGMENTS_MIN, detail),
                    C_BLOOD_FLASH[0], C_BLOOD_FLASH[1], C_BLOOD_FLASH[2], 0.45f * flash);
        }
    }

    private static void rayLine(BufferBuilder b, Matrix4f m,
                                float x1, float z1, float y0, float x2, float z2, float y1,
                                float hw, float[] colInner, float[] colOuter, float alpha) {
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
        float outerAlpha = alpha * 0.4f;

        b.vertex(m, ax1, y0, az1).color(colInner[0], colInner[1], colInner[2], alpha).endVertex();
        b.vertex(m, bx1, y1, bz1).color(colOuter[0], colOuter[1], colOuter[2], outerAlpha).endVertex();
        b.vertex(m, bx2, y1, bz2).color(colOuter[0], colOuter[1], colOuter[2], outerAlpha).endVertex();

        b.vertex(m, ax1, y0, az1).color(colInner[0], colInner[1], colInner[2], alpha).endVertex();
        b.vertex(m, bx2, y1, bz2).color(colOuter[0], colOuter[1], colOuter[2], outerAlpha).endVertex();
        b.vertex(m, ax2, y0, az2).color(colInner[0], colInner[1], colInner[2], alpha).endVertex();
    }

    private static void drawBloodMist(BufferBuilder b, Matrix4f m,
                                      float cx, float cyFoot, float cz, float width, float height,
                                      float time, int seedId,
                                      float rightX, float rightY, float rightZ,
                                      float upX, float upY, float upZ, float detail) {
        float chestY = cyFoot + height * LAUNCH_HEIGHT_FACTOR;
        // 雾团角度是随机种子给的，取前 N 个分布仍是散的
        int mistCount = VisualLod.scale(MIST_COUNT, detail);
        int mistSegments = VisualLod.scaleSegments(DROP_SEGMENTS, DROP_SEGMENTS_MIN, detail);
        for (int i = 0; i < mistCount; i++) {
            long s = seedFor(seedId, i + 1300);
            float baseAngle = rngFloat(s) * TAU;
            s = rngNext(s);
            float radFactor = rngFloat(s);
            s = rngNext(s);
            float heightRand = rngFloat(s);
            s = rngNext(s);
            float sizeRand = 0.75f + 0.5f * rngFloat(s);
            s = rngNext(s);
            float driftPhase = rngFloat(s) * TAU;
            s = rngNext(s);
            float pulsePhase = rngFloat(s) * TAU;

            float driftAngle = baseAngle + Mth.sin(time * 0.9f + driftPhase) * 0.7f;
            float radius = width * 0.35f * radFactor;
            float px = cx + (float) Math.cos(driftAngle) * radius;
            float pz = cz + (float) Math.sin(driftAngle) * radius;
            float py = chestY + (heightRand - 0.5f) * height * 0.4f;

            float pulse = 0.7f + 0.3f * Mth.sin(time * 1.8f + pulsePhase);
            float alpha = MIST_BASE_ALPHA * pulse;
            float size = width * MIST_SIZE_FACTOR * sizeRand;

            VisualColor.lerpInto(SCRATCH_COLOR, BLOOD_MID, BLOOD_BRIGHT, 0.4f + 0.4f * pulse);

            emitSoftDrop(b, m, px, py, pz, size,
                    SCRATCH_COLOR[0], SCRATCH_COLOR[1], SCRATCH_COLOR[2], alpha,
                    rightX, rightY, rightZ, upX, upY, upZ, mistSegments);
        }
    }

    private static void drawDrips(BufferBuilder b, Matrix4f m,
                                  float cx, float cyFoot, float cz, float width, float height,
                                  float time, int seedId, float detail) {
        int dripCount = VisualLod.scale(DRIP_COUNT, detail);
        for (int i = 0; i < dripCount; i++) {
            long s = seedFor(seedId, i + 800);
            float phase = rngFloat(s);
            s = rngNext(s);
            float ang = rngFloat(s) * TAU;
            s = rngNext(s);
            float startHeightFrac = 0.4f + 0.4f * rngFloat(s);

            float t = frac(time * DRIP_RATE + phase);
            float startY = cyFoot + height * startHeightFrac;
            float len = height * 0.2f;
            float headY = startY - t * (startY - cyFoot);
            float tailY = Math.max(cyFoot, headY - len);

            float alpha = 0.7f * (1f - smoothstep(0.75f, 1f, t));
            if (alpha <= 0.01f) {
                continue;
            }

            float px = cx + (float) Math.cos(ang) * width * 0.32f;
            float pz = cz + (float) Math.sin(ang) * width * 0.32f;

            verticalLine(b, m, px, pz, headY, tailY, DRIP_HALF_WIDTH, C_BLOOD_MID, alpha);
        }
    }

    private static void verticalLine(BufferBuilder b, Matrix4f m,
                                     float x, float z, float yTop, float yBottom,
                                     float hw, float[] col, float alpha) {
        if (yTop <= yBottom) {
            return;
        }
        b.vertex(m, x - hw, yTop, z).color(col[0], col[1], col[2], alpha).endVertex();
        b.vertex(m, x + hw, yTop, z).color(col[0], col[1], col[2], alpha).endVertex();
        b.vertex(m, x + hw, yBottom, z).color(col[0], col[1], col[2], 0f).endVertex();

        b.vertex(m, x - hw, yTop, z).color(col[0], col[1], col[2], alpha).endVertex();
        b.vertex(m, x + hw, yBottom, z).color(col[0], col[1], col[2], 0f).endVertex();
        b.vertex(m, x - hw, yBottom, z).color(col[0], col[1], col[2], 0f).endVertex();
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

    private static void emitSoftDrop(BufferBuilder b, Matrix4f m,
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
}
