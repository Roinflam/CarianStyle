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
import pers.roinflam.carianstyle.network.FrostbiteSyncHandler;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import javax.annotation.Nullable;
import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 冻伤最容易一大片实体同时带上（月光剑一挥就是一圈），颜色全走 C_ 常量和 SCRATCH，绘制时不分配。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class FrostbiteMistRenderer {

    // 不能大于 SharedEntityQuery.QUERY_RANGE，否则会漏掉实体
    private static final double CULL = 48.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);
    // 抬一点，防止和地面 z-fighting
    private static final float Y_OFFSET = 0.02f;
    private static final int MOTE_SEGMENTS = 10;
    // 动画时间要用和它的差值再转 float：currentTimeMillis()/1000f 数值太大，float 精度不够，动画会卡住
    private static final long START_MILLIS = System.currentTimeMillis();

    // 4 段还是个饱满的菱形柔光块
    private static final int MOTE_SEGMENTS_MIN = 4;
    private static final int GROUND_SEGMENTS_MIN = 8;
    private static final int FLASH_SEGMENTS_MIN = 6;
    private static final float VAPOR_KEEP_THRESHOLD = 0.5f;

    private static final int ICE_WHITE = 0xEAF6FF;
    private static final int ICE_BLUE = 0x8FD4FF;
    private static final int ICE_DEEP = 0x2E5C82;

    // C_ 开头的是类加载时解包好的常量数组，只读：误当 VisualColor.*Into 的 dst 传进去，配色就永久被改掉了。
    // ICE_DEEP 只当 lerpInto 的插值端点用，所以没有 C_ 常量。
    private static final float[] C_ICE_WHITE = VisualColor.constant(ICE_WHITE);
    private static final float[] C_ICE_BLUE = VisualColor.constant(ICE_BLUE);

    // 写入后要马上用掉，不能跨调用留着：霜地、冰雾、蒸汽依次调用、互不嵌套，所以一个缓冲够用。
    // 以后要是有两个动态色同时存活（比如两端异色的线段），得另加缓冲。只在渲染线程用。
    private static final float[] SCRATCH = new float[VisualColor.RGB];

    private static final float ICE_STAR_ROT_SPEED = 0.15f;
    private static final float ICE_STAR_RADIUS_FACTOR = 0.6f;
    private static final float ICE_STAR_ALPHA = 0.75f;
    private static final float PULSE_PERIOD = 3.0f;
    private static final float PULSE_ACTIVE_RATIO = 0.25f;
    private static final int FLASH_SEGMENTS = 18;

    private static final int GROUND_SEGMENTS = 24;
    private static final float GROUND_RADIUS_FACTOR = 1.7f;
    private static final float GROUND_ALPHA = 0.42f;
    private static final int CRACK_COUNT = 8;
    private static final float CRACK_HALF_WIDTH = 0.03f;
    private static final float CRACK_ALPHA = 0.55f;

    private static final int VAPOR_COUNT = 18;
    private static final float VAPOR_RISE_SPEED = 0.55f;
    private static final float VAPOR_RADIUS_FACTOR = 0.4f;
    private static final float VAPOR_RISE_DIST_FACTOR = 0.35f;
    private static final float VAPOR_BASE_ALPHA = 0.8f;

    private static final int FOG_COUNT = 9;
    private static final float FOG_SIZE_FACTOR = 0.42f;
    private static final float FOG_HEIGHT_FACTOR = 0.55f;
    private static final float FOG_BASE_ALPHA = 0.4f;
    private static final float FOG_DRIFT_SPEED = 0.3f;

    private FrostbiteMistRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 开关判断放在实体查询之前：放进循环里只省得掉绘制，查询和遍历照样要付
        if (!VisualToggle.isEnabled(VisualEffectType.FROSTBITE)) {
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

        MobEffect frostbite = CarianStylePotion.FROSTBITE.get();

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
            if (!hasFrostbite(entity, frostbite)) {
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
            float ryGround = (float) dy + Y_OFFSET;
            float rz = (float) dz;

            drawFrostedGround(builder, matrix, rx, ryGround, rz, width, time, entity.getId(), detail);
            drawIceCrystalStar(builder, matrix, rx, ryGround, rz, width, time, entity.getId(), detail);
            drawFrostFog(builder, matrix, rx, (float) dy, rz, width, height, time, entity.getId(),
                    rightX, rightY, rightZ, upX, upY, upZ, detail);
            if (VisualLod.keepLayer(detail, VAPOR_KEEP_THRESHOLD)) {
                drawColdVapor(builder, matrix, rx, (float) dy, rz, width, height, time, entity.getId(),
                        rightX, rightY, rightZ, upX, upY, upZ, detail);
            }
        }
    }

    // hasEffect 管自己和开始追踪前就带冻伤的；战斗中途才中的，原版不同步效果，要靠 ClientSyncEffectManager
    private static boolean hasFrostbite(LivingEntity entity, @Nullable MobEffect frostbite) {
        if (frostbite != null && entity.hasEffect(frostbite)) {
            return true;
        }
        return ClientSyncEffectManager.shouldRenderEffect(
                FrostbiteSyncHandler.FROSTBITE_SERIAL, entity.getId());
    }

    // 星形本体不参与 LOD：84 个顶点撑起全部辨识度，只有脉冲那一下的中心闪光按细节缩分段
    private static void drawIceCrystalStar(BufferBuilder b, Matrix4f m,
                                           float cx, float cy, float cz, float width,
                                           float time, int seedId, float detail) {
        float rot = time * ICE_STAR_ROT_SPEED + seedId * 0.3f;
        float breath = 0.75f + 0.25f * Mth.sin(time * 1.4f + seedId);

        float pulseCycle = frac(time / PULSE_PERIOD + seedId * 0.17f);
        float pulseBoost = (pulseCycle < PULSE_ACTIVE_RATIO)
                ? (1f - pulseCycle / PULSE_ACTIVE_RATIO) : 0f;

        float radius = width * ICE_STAR_RADIUS_FACTOR * (1f + 0.18f * pulseBoost);
        float hw = Math.max(0.03f, width * 0.018f) * (1f + 0.3f * pulseBoost);
        float alphaMul = breath * (1f + 0.5f * pulseBoost);
        final float[] white = C_ICE_WHITE;
        final float[] blue = C_ICE_BLUE;

        starPolygon(b, m, cx, cz, cy, radius, 8, 3, rot, hw, white, ICE_STAR_ALPHA * alphaMul);
        polygonRing(b, m, cx, cz, cy, radius * 0.55f, 6, -rot * 1.3f, hw * 0.85f, blue,
                ICE_STAR_ALPHA * 0.8f * alphaMul);

        if (pulseBoost > 0.55f) {
            float flash = (pulseBoost - 0.55f) / 0.45f;
            int flashSegments = VisualLod.scaleSegments(FLASH_SEGMENTS, FLASH_SEGMENTS_MIN, detail);
            drawDisc(b, m, cx, cy, cz, width * 0.55f, flashSegments,
                    white[0], white[1], white[2], 0.35f * flash);
        }
    }

    // 裂纹和冰晶星共用旋转相位，角度对齐八个星尖；削减时按步长抽，截断前 N 条会有一半星尖没裂纹。
    private static void drawFrostedGround(BufferBuilder b, Matrix4f m,
                                          float cx, float cy, float cz, float width,
                                          float time, int seedId, float detail) {
        float breath = 0.88f + 0.12f * Mth.sin(time * 1.0f + seedId * 0.5f);
        float radius = width * GROUND_RADIUS_FACTOR * breath;
        VisualColor.lerpInto(SCRATCH, ICE_DEEP, ICE_BLUE,
                0.5f + 0.5f * Mth.sin(time * 0.9f + seedId));
        int segments = VisualLod.scaleSegments(GROUND_SEGMENTS, GROUND_SEGMENTS_MIN, detail);
        drawDisc(b, m, cx, cy, cz, radius, segments,
                SCRATCH[0], SCRATCH[1], SCRATCH[2], GROUND_ALPHA * breath);

        float rot = time * ICE_STAR_ROT_SPEED + seedId * 0.3f;
        float innerR = width * ICE_STAR_RADIUS_FACTOR * 0.95f;

        int drawnCracks = VisualLod.scale(CRACK_COUNT, detail);
        int step = Math.max(1, CRACK_COUNT / drawnCracks);

        for (int i = 0; i < CRACK_COUNT; i += step) {
            // 种子用原始下标 i，抽掉一些后留下的裂纹长度不变
            long s = seedFor(seedId, i + 50);
            float ang = rot + i * (TAU / CRACK_COUNT);
            float len = radius * (0.7f + 0.3f * rngFloat(s));
            float flick = 0.6f + 0.4f * Mth.sin(time * 1.6f + i * 1.1f + seedId);
            float ix = cx + (float) Math.cos(ang) * innerR;
            float iz = cz + (float) Math.sin(ang) * innerR;
            float ox = cx + (float) Math.cos(ang) * len;
            float oz = cz + (float) Math.sin(ang) * len;
            lineF(b, m, ix, iz, ox, oz, cy, CRACK_HALF_WIDTH, C_ICE_WHITE, CRACK_ALPHA * flick, 0f);
        }
    }

    // 位置由 seedFor(entityId, i + 900) 定，按细节截断尾部时留下的轨迹不变
    private static void drawFrostFog(BufferBuilder b, Matrix4f m,
                                     float cx, float cyFoot, float cz, float width, float height,
                                     float time, int seedId,
                                     float rightX, float rightY, float rightZ,
                                     float upX, float upY, float upZ, float detail) {
        int count = VisualLod.scale(FOG_COUNT, detail);
        int segments = VisualLod.scaleSegments(MOTE_SEGMENTS, MOTE_SEGMENTS_MIN, detail);

        for (int i = 0; i < count; i++) {
            long s = seedFor(seedId, i + 900);
            float baseAngle = rngFloat(s) * TAU;
            s = rngNext(s);
            float radFactor = rngFloat(s);
            s = rngNext(s);
            float heightFrac = rngFloat(s);
            s = rngNext(s);
            float sizeRand = 0.8f + 0.5f * rngFloat(s);
            s = rngNext(s);
            float driftPhase = rngFloat(s) * TAU;
            s = rngNext(s);
            float pulsePhase = rngFloat(s) * TAU;

            float driftAngle = baseAngle + Mth.sin(time * FOG_DRIFT_SPEED + driftPhase) * 0.6f;
            float radius = width * 0.3f * radFactor;
            float px = cx + (float) Math.cos(driftAngle) * radius;
            float pz = cz + (float) Math.sin(driftAngle) * radius;
            float py = cyFoot + height * (0.08f + heightFrac * FOG_HEIGHT_FACTOR);

            float pulse = 0.75f + 0.25f * Mth.sin(time * 0.7f + pulsePhase);
            float alpha = FOG_BASE_ALPHA * pulse;
            float size = width * FOG_SIZE_FACTOR * sizeRand;

            VisualColor.lerpInto(SCRATCH, ICE_BLUE, ICE_WHITE,
                    0.5f + 0.5f * Mth.sin(time * 0.5f + i));

            emitVaporWisp(b, m, px, py, pz, size, size,
                    SCRATCH[0], SCRATCH[1], SCRATCH[2], alpha,
                    rightX, rightY, rightZ, upX, upY, upZ, segments);
        }
    }

    private static void drawColdVapor(BufferBuilder b, Matrix4f m,
                                      float cx, float cyFoot, float cz, float width, float height,
                                      float time, int seedId,
                                      float rightX, float rightY, float rightZ,
                                      float upX, float upY, float upZ, float detail) {
        float radius = width * VAPOR_RADIUS_FACTOR;
        float riseDist = height * VAPOR_RISE_DIST_FACTOR;

        int count = VisualLod.scale(VAPOR_COUNT, detail);
        int segments = VisualLod.scaleSegments(MOTE_SEGMENTS, MOTE_SEGMENTS_MIN, detail);

        for (int i = 0; i < count; i++) {
            long s = seedFor(seedId, i + 400);
            float phase = rngFloat(s);
            s = rngNext(s);
            float ang = rngFloat(s) * TAU;
            s = rngNext(s);
            float radFactor = 0.5f + 0.5f * rngFloat(s);
            s = rngNext(s);
            float startHeightFrac = 0.05f + 0.85f * rngFloat(s);
            s = rngNext(s);
            float sizeRand = 0.7f + 0.5f * rngFloat(s);
            s = rngNext(s);
            float swayPhase = rngFloat(s) * TAU;

            float t = frac(time * VAPOR_RISE_SPEED + phase);

            float env;
            if (t < 0.12f) {
                env = t / 0.12f;
            } else if (t > 0.55f) {
                env = 1f - (t - 0.55f) / 0.45f;
            } else {
                env = 1f;
            }
            if (env <= 0f) {
                continue;
            }

            float sway = (float) Math.sin(time * 1.6f + swayPhase) * 0.1f;
            float curRad = radius * radFactor;
            float px = cx + (float) Math.cos(ang) * curRad + sway;
            float pz = cz + (float) Math.sin(ang) * curRad;
            float startY = cyFoot + height * startHeightFrac;
            float py = startY + t * riseDist + Y_OFFSET;

            float twinkle = 0.75f + 0.25f * Mth.sin(time * 3.2f + swayPhase);
            float alpha = VAPOR_BASE_ALPHA * env * twinkle;
            if (alpha <= 0.01f) {
                continue;
            }

            VisualColor.lerpInto(SCRATCH, ICE_BLUE, ICE_WHITE, 0.3f + 0.4f * t);
            float sizeH = 0.06f * sizeRand;
            float sizeV = 0.13f * sizeRand * (1f + 0.4f * t);

            emitVaporWisp(b, m, px, py, pz, sizeH, sizeV,
                    SCRATCH[0], SCRATCH[1], SCRATCH[2], alpha,
                    rightX, rightY, rightZ, upX, upY, upZ, segments);
        }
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

    private static void starPolygon(BufferBuilder b, Matrix4f m, float cx, float cz, float cy,
                                    float radius, int points, int step, float rotation, float hw,
                                    float[] col, float alpha) {
        for (int i = 0; i < points; i++) {
            double a1 = rotation + (Math.PI * 2 * i) / points;
            double a2 = rotation + (Math.PI * 2 * ((i + step) % points)) / points;
            float x1 = cx + radius * (float) Math.cos(a1);
            float z1 = cz + radius * (float) Math.sin(a1);
            float x2 = cx + radius * (float) Math.cos(a2);
            float z2 = cz + radius * (float) Math.sin(a2);
            lineF(b, m, x1, z1, x2, z2, cy, hw, col, alpha, alpha);
        }
    }

    private static void polygonRing(BufferBuilder b, Matrix4f m, float cx, float cz, float cy,
                                    float radius, int sides, float rotation, float hw,
                                    float[] col, float alpha) {
        float prevX = 0f, prevZ = 0f;
        for (int i = 0; i <= sides; i++) {
            double ang = rotation + (Math.PI * 2 * i) / sides;
            float x = cx + radius * (float) Math.cos(ang);
            float z = cz + radius * (float) Math.sin(ang);
            if (i > 0) {
                lineF(b, m, prevX, prevZ, x, z, cy, hw, col, alpha, alpha);
            }
            prevX = x;
            prevZ = z;
        }
    }

    // 两端共用一个颜色数组，只有 alpha 不同，所以 SCRATCH 一个缓冲就够
    private static void lineF(BufferBuilder b, Matrix4f m,
                              float x1, float z1, float x2, float z2, float y,
                              float hw, float[] c, float a1, float a2) {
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

        b.vertex(m, ax1, y, az1).color(c[0], c[1], c[2], a1).endVertex();
        b.vertex(m, bx1, y, bz1).color(c[0], c[1], c[2], a2).endVertex();
        b.vertex(m, bx2, y, bz2).color(c[0], c[1], c[2], a2).endVertex();

        b.vertex(m, ax1, y, az1).color(c[0], c[1], c[2], a1).endVertex();
        b.vertex(m, bx2, y, bz2).color(c[0], c[1], c[2], a2).endVertex();
        b.vertex(m, ax2, y, az2).color(c[0], c[1], c[2], a1).endVertex();
    }

    private static void emitVaporWisp(BufferBuilder b, Matrix4f m,
                                      float cx, float cy, float cz, float sizeH, float sizeV,
                                      float r, float g, float bl, float alpha,
                                      float rightX, float rightY, float rightZ,
                                      float upX, float upY, float upZ, int segments) {
        float pex = 0f, pey = 0f, pez = 0f;
        for (int i = 0; i <= segments; i++) {
            float ang = TAU * i / segments;
            float ca = (float) Math.cos(ang) * sizeH;
            float sa = (float) Math.sin(ang) * sizeV;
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
}
