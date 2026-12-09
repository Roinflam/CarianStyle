package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.client.RenderLevelStageEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.joml.Matrix4f;
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;
import pers.roinflam.carianstyle.network.IncisionSyncHandler;
import pers.roinflam.carianstyle.potion.MobEffectIncision;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import javax.annotation.Nullable;
import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 判定两条：自己进切腹时原版同步完整，hasEffect 就够；看别的实体身上的切腹要靠 ClientSyncEffectManager 那条（见 IncisionSyncHandler）。
// 同一实体可能同时挂着出血，视觉故意反着来：出血向下、鲜红，这里向上、暗红，只有刀痕是高亮的。
// 刀痕在 LOD 下只削分段不削数量，它是切腹唯一的辨识符号。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class IncisionRenderer {

    // 不能大于 SharedEntityQuery.QUERY_RANGE，不然会漏实体
    private static final double CULL = 48.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);
    private static final float Y_OFFSET = 0.02f;
    // 用差值再转 float：currentTimeMillis()/1000f 约 1.7e9，超出 float 精度，逐帧算出来一样，动画不动
    private static final long START_MILLIS = System.currentTimeMillis();

    // SHARD_WX / WY / WZ 的长度跟着它，改了要连 emitShard 里展开的代码一起改
    private static final int SHARD_POINTS = 4;

    private static final int GASH_SEGMENTS_MIN = 4;
    private static final int RIPPLE_SEGMENTS_MIN = 8;
    private static final int HAZE_SEGMENTS_MIN = 4;
    private static final float HAZE_KEEP_THRESHOLD = 0.5f;

    private static final int INCISION_GASH = 0xFF4A55;
    private static final int INCISION_BLOOD = 0xA01824;
    private static final int INCISION_DARK = 0x2A0408;

    // C_ 开头的是类加载时解包好的常量数组，只读：当 VisualColor.*Into 的 dst 传进去会永久污染这个配色
    private static final float[] C_INCISION_GASH = VisualColor.constant(INCISION_GASH);
    private static final float[] C_INCISION_BLOOD = VisualColor.constant(INCISION_BLOOD);
    private static final float[] C_INCISION_DARK = VisualColor.constant(INCISION_DARK);

    // 写进去马上用掉，不跨调用留。刀痕、碎片、涟漪、雾团四个 draw 顺序调用、互不嵌套，所以共用这一个
    private static final float[] SCRATCH_A = new float[VisualColor.RGB];

    // 专给 drawGash 和 SCRATCH_A 配对：emitBillboardQuad 要同时拿着两端的颜色，一个缓冲会被后写的覆盖
    private static final float[] SCRATCH_B = new float[VisualColor.RGB];

    // 只能在 emitShard 里用，写满就画完、不留引用；emitShard 不重入、只在渲染线程跑，所以能用静态缓冲。
    // 别的元素要世界坐标缓冲就另开一组。
    private static final float[] SHARD_WX = new float[SHARD_POINTS];

    private static final float[] SHARD_WY = new float[SHARD_POINTS];

    private static final float[] SHARD_WZ = new float[SHARD_POINTS];

    private static final float GASH_HEIGHT_FACTOR = 0.45f;
    private static final float GASH_HALF_LENGTH_FACTOR = 0.85f;
    private static final float GASH_HALF_THICK_FACTOR = 0.055f;
    private static final int GASH_SEGMENTS = 10;
    private static final float GASH_PULSE_SPEED = 4.5f;
    private static final float GASH_BASE_ALPHA = 0.9f;

    private static final int SHARD_COUNT = 20;
    private static final float SHARD_RISE_SPEED = 0.5f;
    private static final float SHARD_RISE_HEIGHT_FACTOR = 1.15f;
    private static final float SHARD_SPREAD_FACTOR = 0.75f;
    private static final float SHARD_SIZE = 0.10f;
    private static final float SHARD_SPIN_SPEED = 3.2f;
    private static final float SHARD_BASE_ALPHA = 0.85f;

    private static final int RIPPLE_COUNT = 3;
    private static final float RIPPLE_RATE = 0.9f;
    private static final float RIPPLE_MAX_RADIUS_FACTOR = 2.3f;
    private static final int RIPPLE_SEGMENTS = 28;
    private static final float RIPPLE_HALF_WIDTH = 0.055f;
    private static final float RIPPLE_BASE_ALPHA = 0.55f;
    private static final float SPEED_INTENSITY_FALLBACK = 0.5f;

    private static final int HAZE_COUNT = 8;
    private static final float HAZE_SIZE_FACTOR = 0.38f;
    private static final float HAZE_HEIGHT_FACTOR = 0.7f;
    private static final float HAZE_BASE_ALPHA = 0.34f;
    private static final float HAZE_DRIFT_SPEED = 0.45f;
    private static final int HAZE_SEGMENTS = 10;

    private IncisionRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 放在任何实体查询和几何计算之前，放进循环里就只省掉了绘制
        if (!VisualToggle.isEnabled(VisualEffectType.INCISION)) {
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

        MobEffect incision = CarianStylePotion.INCISION.get();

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
            if (!hasIncision(entity, incision)) {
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

            float burst = speedIntensity(entity);

            drawSprintRipples(builder, matrix, rx, ryFoot + Y_OFFSET, rz, width, time,
                    entity.getId(), burst, detail);
            if (VisualLod.keepLayer(detail, HAZE_KEEP_THRESHOLD)) {
                drawBodyHaze(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(),
                        rightX, rightY, rightZ, upX, upY, upZ, detail);
            }
            drawRisingShards(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(),
                    burst, rightX, rightY, rightZ, upX, upY, upZ, detail);
            drawGash(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(),
                    rightX, rightY, rightZ, upX, upY, upZ, detail);
        }
    }

    private static boolean hasIncision(LivingEntity entity, @Nullable MobEffect incision) {
        if (incision != null && entity.hasEffect(incision)) {
            return true;
        }
        return ClientSyncEffectManager.shouldRenderEffect(
                IncisionSyncHandler.INCISION_SERIAL, entity.getId());
    }

    // 移速修正器会同步到客户端，直接拿切腹修正器的实时值当强度：施加时 +1.2，逐 tick 衰减到 +0.3
    private static float speedIntensity(LivingEntity entity) {
        AttributeInstance attribute = entity.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attribute == null) {
            return SPEED_INTENSITY_FALLBACK;
        }
        AttributeModifier modifier = attribute.getModifier(MobEffectIncision.ID);
        if (modifier == null) {
            return SPEED_INTENSITY_FALLBACK;
        }
        double amount = modifier.getAmount();
        return clamp01((float) ((amount - 0.3) / 0.9));
    }

    private static void drawGash(BufferBuilder b, Matrix4f m,
                                 float cx, float cyFoot, float cz, float width, float height,
                                 float time, int seedId,
                                 float rightX, float rightY, float rightZ,
                                 float upX, float upY, float upZ, float detail) {
        float gashY = cyFoot + height * GASH_HEIGHT_FACTOR;
        float beat = Mth.sin(time * GASH_PULSE_SPEED + seedId * 0.7f);
        float pulse = 0.72f + 0.28f * beat * beat * beat * beat; // 四次方 → 尖峰窄、底部平
        float halfLen = width * GASH_HALF_LENGTH_FACTOR * (1f + 0.05f * pulse);
        float halfThick = height * GASH_HALF_THICK_FACTOR * (0.85f + 0.3f * pulse);
        float alpha = GASH_BASE_ALPHA * pulse;

        int segments = VisualLod.scaleSegments(GASH_SEGMENTS, GASH_SEGMENTS_MIN, detail);

        float[] prevCol = SCRATCH_A;
        float[] curCol = SCRATCH_B;
        gashColorInto(prevCol, 0f);

        float prevOffset = -halfLen;
        float prevThick = 0f;
        for (int i = 0; i <= segments; i++) {
            float u = (float) i / segments;
            float offset = -halfLen + u * 2f * halfLen;
            float thick = halfThick * (float) Math.sin(Math.PI * u);

            if (i > 0) {
                float uPrev = (float) (i - 1) / segments;
                gashColorInto(curCol, u);
                float aPrev = alpha * gashAlpha(uPrev);
                float aCur = alpha * gashAlpha(u);

                emitBillboardQuad(b, m, cx, gashY, cz,
                        prevOffset, prevThick, offset, thick,
                        prevCol, aPrev, curCol, aCur,
                        rightX, rightY, rightZ, upX, upY, upZ);

                float[] tmp = prevCol;
                prevCol = curCol;
                curCol = tmp;
            }
            prevOffset = offset;
            prevThick = thick;
        }
    }

    private static void gashColorInto(float[] dst, float u) {
        float d = Math.abs(u - 0.5f) * 2f;
        VisualColor.mixInto(dst, C_INCISION_GASH, C_INCISION_BLOOD, d * d);
    }

    private static float gashAlpha(float u) {
        return (float) Math.sin(Math.PI * u);
    }

    // col0、col1 是同时读的，不能传同一个缓冲，drawGash 用两个缓冲轮换就是为这个
    private static void emitBillboardQuad(BufferBuilder b, Matrix4f m,
                                          float cx, float cy, float cz,
                                          float off0, float thick0, float off1, float thick1,
                                          float[] col0, float a0, float[] col1, float a1,
                                          float rightX, float rightY, float rightZ,
                                          float upX, float upY, float upZ) {
        float x0t = cx + rightX * off0 + upX * thick0;
        float y0t = cy + rightY * off0 + upY * thick0;
        float z0t = cz + rightZ * off0 + upZ * thick0;
        float x0b = cx + rightX * off0 - upX * thick0;
        float y0b = cy + rightY * off0 - upY * thick0;
        float z0b = cz + rightZ * off0 - upZ * thick0;

        float x1t = cx + rightX * off1 + upX * thick1;
        float y1t = cy + rightY * off1 + upY * thick1;
        float z1t = cz + rightZ * off1 + upZ * thick1;
        float x1b = cx + rightX * off1 - upX * thick1;
        float y1b = cy + rightY * off1 - upY * thick1;
        float z1b = cz + rightZ * off1 - upZ * thick1;

        b.vertex(m, x0t, y0t, z0t).color(col0[0], col0[1], col0[2], a0).endVertex();
        b.vertex(m, x0b, y0b, z0b).color(col0[0], col0[1], col0[2], a0).endVertex();
        b.vertex(m, x1b, y1b, z1b).color(col1[0], col1[1], col1[2], a1).endVertex();

        b.vertex(m, x0t, y0t, z0t).color(col0[0], col0[1], col0[2], a0).endVertex();
        b.vertex(m, x1b, y1b, z1b).color(col1[0], col1[1], col1[2], a1).endVertex();
        b.vertex(m, x1t, y1t, z1t).color(col1[0], col1[1], col1[2], a1).endVertex();
    }

    private static void drawRisingShards(BufferBuilder b, Matrix4f m,
                                         float cx, float cyFoot, float cz, float width, float height,
                                         float time, int seedId, float burst,
                                         float rightX, float rightY, float rightZ,
                                         float upX, float upY, float upZ, float detail) {
        int burstCount = Math.max(1, Math.round(SHARD_COUNT * (0.5f + 0.5f * burst)));
        int count = VisualLod.scale(burstCount, detail);
        float startY = cyFoot + height * GASH_HEIGHT_FACTOR;
        float riseHeight = height * SHARD_RISE_HEIGHT_FACTOR;
        float spread = width * SHARD_SPREAD_FACTOR;

        for (int i = 0; i < count; i++) {
            long s = seedFor(seedId, i + 100);
            float phase = rngFloat(s);
            s = rngNext(s);
            float ang = rngFloat(s) * TAU;
            s = rngNext(s);
            float radFactor = 0.25f + 0.75f * rngFloat(s);
            s = rngNext(s);
            float sizeRand = 0.65f + 0.7f * rngFloat(s);
            s = rngNext(s);
            float spinPhase = rngFloat(s) * TAU;
            s = rngNext(s);
            float spinDir = (rngFloat(s) < 0.5f) ? -1f : 1f;

            float t = frac(time * SHARD_RISE_SPEED + phase);

            float env;
            if (t < 0.1f) {
                env = t / 0.1f;
            } else if (t > 0.5f) {
                env = 1f - (t - 0.5f) / 0.5f;
            } else {
                env = 1f;
            }
            if (env <= 0f) {
                continue;
            }

            float alpha = SHARD_BASE_ALPHA * env * (0.55f + 0.45f * burst);
            if (alpha <= 0.01f) {
                continue;
            }

            float rise = t * t * 0.4f + t * 0.6f;
            float curRad = spread * radFactor * (0.35f + 0.65f * t);
            float px = cx + (float) Math.cos(ang) * curRad;
            float pz = cz + (float) Math.sin(ang) * curRad;
            float py = startY + rise * riseHeight;

            if (t < 0.4f) {
                VisualColor.mixInto(SCRATCH_A, C_INCISION_GASH, C_INCISION_BLOOD, t / 0.4f);
            } else {
                VisualColor.mixInto(SCRATCH_A, C_INCISION_BLOOD, C_INCISION_DARK, (t - 0.4f) / 0.6f);
            }
            float size = SHARD_SIZE * sizeRand * (1f - 0.35f * t);
            float rot = time * SHARD_SPIN_SPEED * spinDir + spinPhase;

            emitShard(b, m, px, py, pz, size, rot,
                    SCRATCH_A[0], SCRATCH_A[1], SCRATCH_A[2], alpha,
                    rightX, rightY, rightZ, upX, upY, upZ);
        }
    }

    private static void emitShard(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz, float size, float rot,
                                  float r, float g, float bl, float alpha,
                                  float rightX, float rightY, float rightZ,
                                  float upX, float upY, float upZ) {
        final float longAxis = size * 3f;

        final float l0u = 0f, l0v = longAxis;
        final float l1u = size, l1v = 0f;
        final float l2u = 0f, l2v = -longAxis;
        final float l3u = -size, l3v = 0f;

        final float cosR = (float) Math.cos(rot);
        final float sinR = (float) Math.sin(rot);

        final float[] wx = SHARD_WX;
        final float[] wy = SHARD_WY;
        final float[] wz = SHARD_WZ;

        wx[0] = cx + rightX * (l0u * cosR - l0v * sinR) + upX * (l0u * sinR + l0v * cosR);
        wy[0] = cy + rightY * (l0u * cosR - l0v * sinR) + upY * (l0u * sinR + l0v * cosR);
        wz[0] = cz + rightZ * (l0u * cosR - l0v * sinR) + upZ * (l0u * sinR + l0v * cosR);

        wx[1] = cx + rightX * (l1u * cosR - l1v * sinR) + upX * (l1u * sinR + l1v * cosR);
        wy[1] = cy + rightY * (l1u * cosR - l1v * sinR) + upY * (l1u * sinR + l1v * cosR);
        wz[1] = cz + rightZ * (l1u * cosR - l1v * sinR) + upZ * (l1u * sinR + l1v * cosR);

        wx[2] = cx + rightX * (l2u * cosR - l2v * sinR) + upX * (l2u * sinR + l2v * cosR);
        wy[2] = cy + rightY * (l2u * cosR - l2v * sinR) + upY * (l2u * sinR + l2v * cosR);
        wz[2] = cz + rightZ * (l2u * cosR - l2v * sinR) + upZ * (l2u * sinR + l2v * cosR);

        wx[3] = cx + rightX * (l3u * cosR - l3v * sinR) + upX * (l3u * sinR + l3v * cosR);
        wy[3] = cy + rightY * (l3u * cosR - l3v * sinR) + upY * (l3u * sinR + l3v * cosR);
        wz[3] = cz + rightZ * (l3u * cosR - l3v * sinR) + upZ * (l3u * sinR + l3v * cosR);

        for (int i = 0; i < SHARD_POINTS; i++) {
            int j = (i + 1) % SHARD_POINTS;
            b.vertex(m, cx, cy, cz).color(r, g, bl, alpha).endVertex();
            b.vertex(m, wx[i], wy[i], wz[i]).color(r, g, bl, 0f).endVertex();
            b.vertex(m, wx[j], wy[j], wz[j]).color(r, g, bl, 0f).endVertex();
        }
    }

    private static void drawSprintRipples(BufferBuilder b, Matrix4f m,
                                          float cx, float cy, float cz, float width,
                                          float time, int seedId, float burst, float detail) {
        if (burst <= 0.02f) {
            return;
        }
        int burstCount = Math.max(1, Math.round(RIPPLE_COUNT * (0.4f + 0.6f * burst)));
        int count = VisualLod.scale(burstCount, detail);
        int segments = VisualLod.scaleSegments(RIPPLE_SEGMENTS, RIPPLE_SEGMENTS_MIN, detail);
        float maxRadius = width * RIPPLE_MAX_RADIUS_FACTOR * (0.6f + 0.4f * burst);
        float rate = RIPPLE_RATE * (0.7f + 0.6f * burst);

        for (int i = 0; i < count; i++) {
            float phase = (float) i / count;
            float t = frac(time * rate + phase + seedId * 0.11f);
            float radius = maxRadius * easeOutCubic(t);
            if (radius <= 0.08f) {
                continue;
            }
            float alpha = RIPPLE_BASE_ALPHA * (1f - t) * smoothstep(0f, 0.12f, t) * burst;
            if (alpha <= 0.01f) {
                continue;
            }
            VisualColor.mixInto(SCRATCH_A, C_INCISION_BLOOD, C_INCISION_DARK, t);
            ring(b, m, cx, cy, cz, radius, segments, RIPPLE_HALF_WIDTH, SCRATCH_A, alpha);
        }
    }

    private static void drawBodyHaze(BufferBuilder b, Matrix4f m,
                                     float cx, float cyFoot, float cz, float width, float height,
                                     float time, int seedId,
                                     float rightX, float rightY, float rightZ,
                                     float upX, float upY, float upZ, float detail) {
        int count = VisualLod.scale(HAZE_COUNT, detail);
        int segments = VisualLod.scaleSegments(HAZE_SEGMENTS, HAZE_SEGMENTS_MIN, detail);

        for (int i = 0; i < count; i++) {
            long s = seedFor(seedId, i + 700);
            float baseAngle = rngFloat(s) * TAU;
            s = rngNext(s);
            float radFactor = rngFloat(s);
            s = rngNext(s);
            float heightFrac = rngFloat(s);
            s = rngNext(s);
            float sizeRand = 0.75f + 0.5f * rngFloat(s);
            s = rngNext(s);
            float driftPhase = rngFloat(s) * TAU;
            s = rngNext(s);
            float pulsePhase = rngFloat(s) * TAU;

            float driftAngle = baseAngle + Mth.sin(time * HAZE_DRIFT_SPEED + driftPhase) * 0.55f;
            float radius = width * 0.3f * radFactor;
            float px = cx + (float) Math.cos(driftAngle) * radius;
            float pz = cz + (float) Math.sin(driftAngle) * radius;
            float py = cyFoot + height * (0.25f + heightFrac * HAZE_HEIGHT_FACTOR);

            float pulse = 0.72f + 0.28f * Mth.sin(time * 0.85f + pulsePhase);
            float alpha = HAZE_BASE_ALPHA * pulse;
            float size = width * HAZE_SIZE_FACTOR * sizeRand;

            VisualColor.mixInto(SCRATCH_A, C_INCISION_DARK, C_INCISION_BLOOD, 0.35f + 0.4f * pulse);

            emitSoftMote(b, m, px, py, pz, size,
                    SCRATCH_A[0], SCRATCH_A[1], SCRATCH_A[2], alpha,
                    rightX, rightY, rightZ, upX, upY, upZ, segments);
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
