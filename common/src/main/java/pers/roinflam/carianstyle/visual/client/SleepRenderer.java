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
import pers.roinflam.carianstyle.network.SleepSyncHandler;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import javax.annotation.Nullable;
import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// hasEffect 之外还要看 ClientSyncEffectManager，后者才是主力：睡眠多给交战中的敌人，已被追踪的实体原版不再下发效果变化（见 SleepSyncHandler）。
// 被睡的玩家有失明，这套视觉是给施法者和旁观者远看确认的；动效刻意压到其它特效的几分之一，慢本身就是辨识特征。
// 螺旋可以直接减段数：u = i / segments 总是覆盖 0→1，减段只让折线变粗糙，不改圈数和起止；均布的元素减总数才会改方位。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class SleepRenderer {

    /** 距离裁剪（格）。必须 ≤ {@link SharedEntityQuery#QUERY_RANGE}，否则会漏掉实体。 */
    private static final double CULL = 48.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);
    private static final float Y_OFFSET = 0.02f;
    private static final long START_MILLIS = System.currentTimeMillis();

    // 也是 PETAL_WX / PETAL_WY / PETAL_WZ 的长度，改了要一起改三个缓冲和 emitPetal 里展开的代码
    private static final int PETAL_POINTS = 6;

    // 2.25 圈 20 段约每圈 9 段，再少就看得出是多边形；螺旋是睡眠唯一的标志，不能牺牲形状
    private static final int SPIRAL_SEGMENTS_MIN = 20;
    private static final int MIST_SEGMENTS_MIN = 8;

    private static final int SLEEP_PETAL = 0xF2EDE0;
    private static final int SLEEP_MIST = 0xBFC8DE;
    private static final int SLEEP_DEEP = 0x6E7695;

    // 只读，别当 VisualColor.*Into 的 dst 传：Java 没有不可变数组，写进去就永久污染这个配色
    private static final float[] C_SLEEP_PETAL = VisualColor.constant(SLEEP_PETAL);
    private static final float[] C_SLEEP_MIST = VisualColor.constant(SLEEP_MIST);

    // 螺旋、花瓣、雾盘三处顺序调用、互不嵌套，可以共用；写进去要马上用掉，不能跨调用留着
    private static final float[] SCRATCH_A = new float[VisualColor.RGB];

    // 和 SCRATCH_A 配对给螺旋用：lineGradient 要同时拿着两端的颜色，一个缓冲不够
    private static final float[] SCRATCH_B = new float[VisualColor.RGB];

    // 只能在 emitPetal 里用，写满就画完、不再引用；emitPetal 不重入且只在渲染线程跑，所以能静态复用
    private static final float[] PETAL_WX = new float[PETAL_POINTS];

    private static final float[] PETAL_WY = new float[PETAL_POINTS];

    private static final float[] PETAL_WZ = new float[PETAL_POINTS];

    private static final float SPIRAL_HEIGHT_FACTOR = 1.35f;
    private static final float SPIRAL_TURNS = 2.25f;
    private static final float SPIRAL_RADIUS_FACTOR = 0.85f;
    private static final int SPIRAL_SEGMENTS = 48;
    private static final float SPIRAL_ROT_SPEED = 0.55f;
    private static final float SPIRAL_HALF_WIDTH = 0.035f;
    private static final float SPIRAL_BASE_ALPHA = 0.8f;

    private static final int PETAL_COUNT = 10;
    private static final float PETAL_FALL_SPEED = 0.085f;
    private static final float PETAL_START_HEIGHT_FACTOR = 1.6f;
    private static final float PETAL_SPREAD_FACTOR = 0.8f;
    private static final float PETAL_SIZE = 0.075f;
    private static final float PETAL_SPIN_SPEED = 0.7f;
    private static final float PETAL_BASE_ALPHA = 0.85f;

    private static final int MIST_SEGMENTS = 24;
    private static final float MIST_RADIUS_FACTOR = 1.35f;
    private static final float MIST_BASE_ALPHA = 0.28f;
    private static final float MIST_BREATH_SPEED = 0.35f;

    private SleepRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 开关要在实体查询之前查，放进循环里就只省了绘制，SharedEntityQuery 和遍历的开销照付
        if (!VisualToggle.isEnabled(VisualEffectType.SLEEP)) {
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

        MobEffect sleep = CarianStylePotion.SLEEP.get();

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
            if (!isAsleep(entity, sleep)) {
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
            // 这个渲染器接 VisualLod 主要就为这一行：有渲染器不登记，全局 crowdFactor 就会被高估
            VisualLod.countInstance();

            float width = entity.getBbWidth();
            float height = entity.getBbHeight();

            float rx = (float) dx;
            float ryFoot = (float) dy;
            float rz = (float) dz;

            drawSlumberMist(builder, matrix, rx, ryFoot + Y_OFFSET, rz, width, time, entity.getId(), detail);
            drawPetals(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(),
                    rightX, rightY, rightZ, upX, upY, upZ, detail);
            drawHypnoticSpiral(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(), detail);
        }
    }

    private static boolean isAsleep(LivingEntity entity, @Nullable MobEffect sleep) {
        if (sleep != null && entity.hasEffect(sleep)) {
            return true;
        }
        return ClientSyncEffectManager.shouldRenderEffect(SleepSyncHandler.SLEEP_SERIAL, entity.getId());
    }

    // 颜色用滚动双缓冲：本段末端色就是下一段的起点色，算完一段对调 SCRATCH_A / SCRATCH_B，每段只插值一次。
    // 两个缓冲缺一不可，lineGradient 要同时读两端颜色，共用一个整条螺旋会变成纯色。
    private static void drawHypnoticSpiral(BufferBuilder b, Matrix4f m,
                                           float cx, float cyFoot, float cz,
                                           float width, float height,
                                           float time, int seedId, float detail) {
        float rot = time * SPIRAL_ROT_SPEED + seedId * 0.7f;
        float bob = Mth.sin(time * 0.5f + seedId * 0.4f) * 0.09f;
        float spiralY = cyFoot + height * SPIRAL_HEIGHT_FACTOR + bob;
        float maxRadius = width * SPIRAL_RADIUS_FACTOR;

        int segments = VisualLod.scaleSegments(SPIRAL_SEGMENTS, SPIRAL_SEGMENTS_MIN, detail);

        float totalAngle = TAU * SPIRAL_TURNS;
        float prevX = cx;
        float prevZ = cz;

        float[] prevCol = SCRATCH_A;
        float[] curCol = SCRATCH_B;
        VisualColor.mixInto(prevCol, C_SLEEP_PETAL, C_SLEEP_MIST, 0f);

        for (int i = 1; i <= segments; i++) {
            float u = (float) i / segments;
            float theta = totalAngle * u + rot;
            float r = maxRadius * u;
            float x = cx + r * (float) Math.cos(theta);
            float z = cz + r * (float) Math.sin(theta);

            float hw = SPIRAL_HALF_WIDTH * (1f - u * 0.45f);
            float alpha = SPIRAL_BASE_ALPHA * (1f - u * 0.75f);
            VisualColor.mixInto(curCol, C_SLEEP_PETAL, C_SLEEP_MIST, u);

            float uPrev = (float) (i - 1) / segments;
            float alphaPrev = SPIRAL_BASE_ALPHA * (1f - uPrev * 0.75f);

            lineGradient(b, m, prevX, prevZ, x, z, spiralY, hw, prevCol, alphaPrev, curCol, alpha);

            float[] tmp = prevCol;
            prevCol = curCol;
            curCol = tmp;

            prevX = x;
            prevZ = z;
        }

        spark(b, m, cx, cz, spiralY, width * 0.12f + 0.05f, C_SLEEP_PETAL, 0.65f);
    }

    // 花瓣位置由 seedFor(entityId, i + 200) 定，按细节系数截掉尾部时剩下的轨迹不变，拉近时是多飘下几片而不是重新洗牌
    private static void drawPetals(BufferBuilder b, Matrix4f m,
                                   float cx, float cyFoot, float cz,
                                   float width, float height,
                                   float time, int seedId,
                                   float rightX, float rightY, float rightZ,
                                   float upX, float upY, float upZ, float detail) {
        float startHeight = height * PETAL_START_HEIGHT_FACTOR;
        float spread = width * PETAL_SPREAD_FACTOR;

        int count = VisualLod.scale(PETAL_COUNT, detail);

        for (int i = 0; i < count; i++) {
            long s = seedFor(seedId, i + 200);
            float phase = rngFloat(s);
            s = rngNext(s);
            float ang = rngFloat(s) * TAU;
            s = rngNext(s);
            float radFactor = 0.25f + 0.75f * rngFloat(s);
            s = rngNext(s);
            float sizeRand = 0.7f + 0.6f * rngFloat(s);
            s = rngNext(s);
            float swayPhase = rngFloat(s) * TAU;
            s = rngNext(s);
            float spinPhase = rngFloat(s) * TAU;

            float t = frac(time * PETAL_FALL_SPEED + phase);

            float env;
            if (t < 0.12f) {
                env = t / 0.12f;
            } else if (t > 0.8f) {
                env = 1f - (t - 0.8f) / 0.2f;
            } else {
                env = 1f;
            }
            if (env <= 0f) {
                continue;
            }

            float sway = Mth.sin(time * 0.45f + swayPhase) * 0.22f;
            float curRad = spread * radFactor;
            float px = cx + (float) Math.cos(ang) * curRad + sway;
            float pz = cz + (float) Math.sin(ang) * curRad;
            float py = cyFoot + startHeight * (1f - t) + Y_OFFSET;

            float alpha = PETAL_BASE_ALPHA * env;
            if (alpha <= 0.01f) {
                continue;
            }

            VisualColor.mixInto(SCRATCH_A, C_SLEEP_PETAL, C_SLEEP_MIST, t * 0.5f);
            float size = PETAL_SIZE * sizeRand;
            float rot = time * PETAL_SPIN_SPEED + spinPhase;

            emitPetal(b, m, px, py, pz, size, rot,
                    SCRATCH_A[0], SCRATCH_A[1], SCRATCH_A[2], alpha,
                    rightX, rightY, rightZ, upX, upY, upZ);
        }
    }

    private static void drawSlumberMist(BufferBuilder b, Matrix4f m,
                                        float cx, float cy, float cz, float width,
                                        float time, int seedId, float detail) {
        float breath = 0.9f + 0.1f * Mth.sin(time * MIST_BREATH_SPEED + seedId * 0.6f);
        float radius = width * MIST_RADIUS_FACTOR * breath;
        VisualColor.lerpInto(SCRATCH_A, SLEEP_DEEP, SLEEP_MIST,
                0.5f + 0.5f * Mth.sin(time * 0.3f + seedId));
        int segments = VisualLod.scaleSegments(MIST_SEGMENTS, MIST_SEGMENTS_MIN, detail);
        drawDisc(b, m, cx, cy, cz, radius, segments,
                SCRATCH_A[0], SCRATCH_A[1], SCRATCH_A[2], MIST_BASE_ALPHA * breath);
    }

    // 轮廓点固定 6 个、不跟 LOD 缩放，再少就不成花瓣形；花瓣只靠减片数削减
    private static void emitPetal(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz, float size, float rot,
                                  float r, float g, float bl, float alpha,
                                  float rightX, float rightY, float rightZ,
                                  float upX, float upY, float upZ) {
        // 横向略宽的椭圆，比正圆像花瓣、比尖菱形柔和
        final float l0u = 0f, l0v = size * 1.05f;
        final float l1u = size * 0.85f, l1v = size * 0.5f;
        final float l2u = size * 0.85f, l2v = -size * 0.5f;
        final float l3u = 0f, l3v = -size * 1.05f;
        final float l4u = -size * 0.85f, l4v = -size * 0.5f;
        final float l5u = -size * 0.85f, l5v = size * 0.5f;

        final float cosR = (float) Math.cos(rot);
        final float sinR = (float) Math.sin(rot);

        final float[] wx = PETAL_WX;
        final float[] wy = PETAL_WY;
        final float[] wz = PETAL_WZ;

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

        wx[4] = cx + rightX * (l4u * cosR - l4v * sinR) + upX * (l4u * sinR + l4v * cosR);
        wy[4] = cy + rightY * (l4u * cosR - l4v * sinR) + upY * (l4u * sinR + l4v * cosR);
        wz[4] = cz + rightZ * (l4u * cosR - l4v * sinR) + upZ * (l4u * sinR + l4v * cosR);

        wx[5] = cx + rightX * (l5u * cosR - l5v * sinR) + upX * (l5u * sinR + l5v * cosR);
        wy[5] = cy + rightY * (l5u * cosR - l5v * sinR) + upY * (l5u * sinR + l5v * cosR);
        wz[5] = cz + rightZ * (l5u * cosR - l5v * sinR) + upZ * (l5u * sinR + l5v * cosR);

        for (int i = 0; i < PETAL_POINTS; i++) {
            int j = (i + 1) % PETAL_POINTS;
            b.vertex(m, cx, cy, cz).color(r, g, bl, alpha).endVertex();
            b.vertex(m, wx[i], wy[i], wz[i]).color(r, g, bl, 0f).endVertex();
            b.vertex(m, wx[j], wy[j], wz[j]).color(r, g, bl, 0f).endVertex();
        }
    }

    // col1 和 col2 会同时读，调用方不能传同一个缓冲
    private static void lineGradient(BufferBuilder b, Matrix4f m,
                                     float x1, float z1, float x2, float z2, float y,
                                     float hw, float[] col1, float a1, float[] col2, float a2) {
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

        b.vertex(m, ax1, y, az1).color(col1[0], col1[1], col1[2], a1).endVertex();
        b.vertex(m, bx1, y, bz1).color(col2[0], col2[1], col2[2], a2).endVertex();
        b.vertex(m, bx2, y, bz2).color(col2[0], col2[1], col2[2], a2).endVertex();

        b.vertex(m, ax1, y, az1).color(col1[0], col1[1], col1[2], a1).endVertex();
        b.vertex(m, bx2, y, bz2).color(col2[0], col2[1], col2[2], a2).endVertex();
        b.vertex(m, ax2, y, az2).color(col1[0], col1[1], col1[2], a1).endVertex();
    }

    private static void spark(BufferBuilder b, Matrix4f m, float px, float pz, float y,
                              float size, float[] col, float alpha) {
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
}
