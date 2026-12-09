package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.client.RenderLevelStageEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.joml.Matrix4f;
import pers.roinflam.carianstyle.entity.projectile.EntityGlintblades;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 不走 AoeEffectPacket，完全由实体驱动：辉剑本身在同步，位置、朝向、蓄力客户端都有，悬浮期又长达 55~125 tick，一次性特效对不齐。
// 辉剑是 ThrowableProjectile，不在生物那份共享列表里，要从 SharedEntityQuery.glintbladesNearCamera 取。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class GlintbladesEffectRenderer {

    // 不能大于 SharedEntityQuery.PROJECTILE_QUERY_RANGE，否则会漏掉辉剑
    private static final double CULL = 64.0;
    private static final double CULL_SQR = CULL * CULL;

    private static final float TAU = (float) (Math.PI * 2.0);

    // 动画时间要用和它的差值再转 float：currentTimeMillis()/1000f 约 1.7e9，超出 float 精度，逐帧算出来都一样，动画就停了
    private static final long START_MILLIS = System.currentTimeMillis();

    // 要和 GlintbladesRender.APPEAR_TICKS 一致
    private static final float APPEAR_TICKS = 5.0f;

    private static final int GLINT_CORE = 0xEAF4FF;
    private static final int GLINT_BLUE = 0x8FD2FF;
    private static final int GLINT_DEEP = 0x3A6FC0;

    // C_ 开头的是类加载时解包好的常量数组，只读：误当 VisualColor.*Into 的 dst 传进去，配色就永久被改掉了
    private static final float[] C_CORE = VisualColor.constant(GLINT_CORE);
    private static final float[] C_BLUE = VisualColor.constant(GLINT_BLUE);
    private static final float[] C_DEEP = VisualColor.constant(GLINT_DEEP);

    // 写入后要马上用掉，不能跨调用留着；以后加两端异色的渐变线段得另加缓冲。只在渲染线程用。
    private static final float[] SCRATCH = new float[VisualColor.RGB];

    // 物品模型对角线半长约 0.707，取小一点贴合看得见的刀尖
    private static final float TIP_FACTOR = 0.62f;
    private static final float HILT_FACTOR = -0.56f;

    private static final int RUNE_SEGMENTS = 28;
    private static final int RUNE_SEGMENTS_MIN = 10;
    private static final float RUNE_RADIUS_FACTOR = 0.52f;
    private static final float RUNE_ROT_SPEED = 1.05f;
    private static final int RUNE_TICK_COUNT = 12;
    private static final float RUNE_BASE_ALPHA = 0.85f;

    private static final int MOTE_COUNT = 6;
    private static final float MOTE_ORBIT_SPEED = 1.7f;

    private static final int TRAIL_SEGMENTS = 9;
    private static final int TRAIL_SEGMENTS_MIN = 3;
    private static final float TRAIL_LENGTH_FACTOR = 2.2f;

    private static final float MOTE_KEEP_THRESHOLD = 0.4f;
    private static final float RUNE_TICK_KEEP_THRESHOLD = 0.5f;

    private GlintbladesEffectRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 开关判断放在实体查询之前：放进循环里只省得掉绘制，查询和遍历照样要付
        if (!VisualToggle.isEnabled(VisualEffectType.GLINTBLADES)) {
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

        List<EntityGlintblades> blades = SharedEntityQuery.glintbladesNearCamera(mc, cam);
        if (blades.isEmpty()) {
            return;
        }

        Matrix4f matrix = VisualBatch.matrix();
        float partial = VisualBatch.partialTick();
        float time = (System.currentTimeMillis() - START_MILLIS) / 1000f;

        for (EntityGlintblades blade : blades) {
            Vec3 dir = blade.getAimDirection(partial);
            if (dir == null) {
                // 目标已卸载、还没发射时拿不到朝向。本体渲染器会退回竖直姿态，
                // 但特效要靠刀身轴建坐标系，方向不可靠时宁可不画，也别画歪
                continue;
            }

            Vec3 center = blade.getRenderCenter(partial);
            double ddx = center.x - cam.x;
            double ddy = center.y - cam.y;
            double ddz = center.z - cam.z;
            double distSqr = ddx * ddx + ddy * ddy + ddz * ddz;
            if (distSqr > CULL_SQR) {
                continue;
            }

            float size = blade.getSize();
            // 和本体渲染器用同一条曲线，特效才和剑身同步浮现
            float appear = easeOutCubic(Mth.clamp((blade.tickCount + partial) / APPEAR_TICKS, 0f, 1f));
            if (appear <= 0.02f || size <= 1.0e-4f) {
                continue;
            }

            // 按到剑体边界的距离取，不按到中心：巨剑阵的剑 size 7.5，贴着站时到中心也不近，按中心算会被误削
            double visualRadius = size * TIP_FACTOR;
            double edge = Math.max(0.0, Math.sqrt(distSqr) - visualRadius);
            float detail = VisualLod.detail(edge * edge);
            VisualLod.countInstance();

            float dx = (float) dir.x;
            float dy = (float) dir.y;
            float dz = (float) dir.z;
            // 参考轴：与刀身轴尽量不平行，避免叉积退化
            float hx, hy, hz;
            if (Math.abs(dy) < 0.95f) {
                hx = 0f;
                hy = 1f;
                hz = 0f;
            } else {
                hx = 1f;
                hy = 0f;
                hz = 0f;
            }
            float ux = dy * hz - dz * hy;
            float uy = dz * hx - dx * hz;
            float uz = dx * hy - dy * hx;
            float ulen = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
            if (ulen < 1.0e-6f) {
                continue;
            }
            ux /= ulen;
            uy /= ulen;
            uz /= ulen;
            // d、u 都是单位向量且正交，w 不用再归一化
            float wx = dy * uz - dz * uy;
            float wy = dz * ux - dx * uz;
            float wz = dx * uy - dy * ux;

            float cx = (float) ddx;
            float cy = (float) ddy;
            float cz = (float) ddz;
            float tipX = cx + dx * size * TIP_FACTOR;
            float tipY = cy + dy * size * TIP_FACTOR;
            float tipZ = cz + dz * size * TIP_FACTOR;
            float hiltX = cx + dx * size * HILT_FACTOR;
            float hiltY = cy + dy * size * HILT_FACTOR;
            float hiltZ = cz + dz * size * HILT_FACTOR;

            boolean shooted = blade.isShooted();
            float charge = blade.getChargeProgress();
            int seedId = blade.getId();

            if (!shooted) {
                drawRuneCircle(builder, matrix, hiltX, hiltY, hiltZ,
                        ux, uy, uz, wx, wy, wz, size, appear, charge, time, seedId, detail);

                if (VisualLod.keepLayer(detail, MOTE_KEEP_THRESHOLD)) {
                    drawOrbitMotes(builder, matrix, cx, cy, cz, dx, dy, dz,
                            ux, uy, uz, wx, wy, wz, size, appear, charge, time, seedId, detail);
                }
            } else {
                drawTrail(builder, matrix, blade, hiltX, hiltY, hiltZ, dx, dy, dz,
                        ux, uy, uz, wx, wy, wz, size, appear, detail);
            }

            float coreAlpha = appear * (shooted ? 0.95f : (0.45f + 0.45f * charge));
            float corePulse = 0.85f + 0.15f * Mth.sin(time * 6f + seedId);
            billboardDiamond(builder, matrix, tipX, tipY, tipZ,
                    size * 0.17f * corePulse, C_CORE, coreAlpha);
        }
    }

    // 法阵平面垂直于刀身轴，从椭圆投影就能看出这把剑对着谁。
    // 六芒星不削：只有 36 个顶点，却是辉石魔法的标志，六个顶点均布，少一个就不成六芒星了。
    private static void drawRuneCircle(BufferBuilder b, Matrix4f m,
                                       float cx, float cy, float cz,
                                       float ux, float uy, float uz,
                                       float wx, float wy, float wz,
                                       float size, float appear, float charge,
                                       float time, int seedId, float detail) {
        // 蓄力越满转得越快越亮，给被瞄准的人一个快飞出来的预警
        float rot = time * RUNE_ROT_SPEED * (1f + charge * 1.8f) + seedId * 0.7f;
        float breath = 0.92f + 0.08f * Mth.sin(time * 2.2f + seedId * 0.5f);
        float radius = size * RUNE_RADIUS_FACTOR * breath * appear;
        if (radius <= 1.0e-3f) {
            return;
        }
        float alpha = RUNE_BASE_ALPHA * appear * (0.5f + 0.5f * charge);
        int segments = VisualLod.scaleSegments(RUNE_SEGMENTS, RUNE_SEGMENTS_MIN, detail);
        float bandHalf = Math.max(0.008f, size * 0.022f);

        axialRing(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz,
                radius - bandHalf, radius + bandHalf, segments, rot, C_BLUE, alpha, alpha);
        axialRing(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz,
                radius + bandHalf, radius + bandHalf + size * 0.09f, segments, rot,
                C_BLUE, alpha * 0.35f, 0f);
        float innerRadius = radius * 0.60f;
        axialRing(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz,
                innerRadius - bandHalf * 0.8f, innerRadius + bandHalf * 0.8f, segments, -rot * 1.25f,
                C_DEEP, alpha * 0.8f, alpha * 0.8f);

        float starRadius = radius * 0.82f;
        float starHalf = Math.max(0.007f, size * 0.018f);
        for (int i = 0; i < 6; i++) {
            float a1 = rot + TAU * i / 6f;
            float a2 = rot + TAU * ((i + 2) % 6) / 6f;
            planeLine(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz,
                    starRadius * Mth.cos(a1), starRadius * Mth.sin(a1),
                    starRadius * Mth.cos(a2), starRadius * Mth.sin(a2),
                    starHalf, C_CORE, alpha * 0.9f, alpha * 0.9f);
        }

        // 按步长抽，不能截断，截断法阵就缺一块
        if (VisualLod.keepLayer(detail, RUNE_TICK_KEEP_THRESHOLD)) {
            int drawn = VisualLod.scale(RUNE_TICK_COUNT, detail);
            int step = Math.max(1, RUNE_TICK_COUNT / drawn);
            float rStart = radius + bandHalf + size * 0.03f;
            float rEnd = rStart + size * 0.10f;
            float tickHalf = Math.max(0.006f, size * 0.014f);
            for (int i = 0; i < RUNE_TICK_COUNT; i += step) {
                float a = -rot * 0.6f + TAU * i / RUNE_TICK_COUNT;
                float ca = Mth.cos(a);
                float sa = Mth.sin(a);
                planeLine(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz,
                        rStart * ca, rStart * sa, rEnd * ca, rEnd * sa,
                        tickHalf, C_BLUE, alpha * 0.5f, 0f);
            }
        }
    }

    private static void drawOrbitMotes(BufferBuilder b, Matrix4f m,
                                       float cx, float cy, float cz,
                                       float dx, float dy, float dz,
                                       float ux, float uy, float uz,
                                       float wx, float wy, float wz,
                                       float size, float appear, float charge,
                                       float time, int seedId, float detail) {
        int drawn = VisualLod.scale(MOTE_COUNT, detail);
        int step = Math.max(1, MOTE_COUNT / drawn);
        float orbitRadius = size * 0.42f;
        float rot = time * MOTE_ORBIT_SPEED * (1f + charge) + seedId * 0.4f;

        for (int i = 0; i < MOTE_COUNT; i += step) {
            float a = rot + TAU * i / MOTE_COUNT;
            float along = Mth.sin(time * 0.9f + i * 1.3f + seedId * 0.2f) * size * 0.35f;
            float r = orbitRadius * (0.75f + 0.25f * Mth.sin(time * 1.4f + i * 2.1f));
            float ca = Mth.cos(a);
            float sa = Mth.sin(a);
            float px = cx + dx * along + (ux * ca + wx * sa) * r;
            float py = cy + dy * along + (uy * ca + wy * sa) * r;
            float pz = cz + dz * along + (uz * ca + wz * sa) * r;

            float twinkle = 0.5f + 0.5f * Mth.sin(time * 4.5f + i * 1.7f + seedId);
            float alpha = appear * (0.35f + 0.4f * charge) * twinkle;
            if (alpha <= 0.01f) {
                continue;
            }
            VisualColor.mixInto(SCRATCH, C_BLUE, C_CORE, twinkle);
            billboardDiamond(b, m, px, py, pz, size * 0.055f * (0.7f + 0.5f * twinkle),
                    SCRATCH, alpha);
        }
    }

    // 不存历史位置：辉剑追踪插值平滑、轨迹接近直线，沿 -d 外推和逐 tick 连线看不出差别，
    // 还省掉每个实体一份环形缓冲
    private static void drawTrail(BufferBuilder b, Matrix4f m, EntityGlintblades blade,
                                  float hiltX, float hiltY, float hiltZ,
                                  float dx, float dy, float dz,
                                  float ux, float uy, float uz,
                                  float wx, float wy, float wz,
                                  float size, float appear, float detail) {
        double speed = blade.getDeltaMovement().length();
        float speedFactor = (float) Math.min(speed / 1.5, 1.0);
        if (speedFactor <= 0.05f) {
            return;
        }
        float total = size * TRAIL_LENGTH_FACTOR * speedFactor;
        int segments = VisualLod.scaleSegments(TRAIL_SEGMENTS, TRAIL_SEGMENTS_MIN, detail);
        float halfWidth = size * 0.13f;

        for (int i = 0; i < segments; i++) {
            float t0 = (float) i / segments;
            float t1 = (float) (i + 1) / segments;
            float d0 = t0 * total;
            float d1 = t1 * total;

            float a0 = appear * 0.75f * (1f - t0) * (1f - t0);
            float a1 = appear * 0.75f * (1f - t1) * (1f - t1);
            float hw = halfWidth * (1f - 0.8f * t0);
            VisualColor.mixInto(SCRATCH, C_BLUE, C_DEEP, t0);

            crossQuadAlong(b, m,
                    hiltX - dx * d0, hiltY - dy * d0, hiltZ - dz * d0,
                    hiltX - dx * d1, hiltY - dy * d1, hiltZ - dz * d1,
                    hw, ux, uy, uz, wx, wy, wz, SCRATCH, a0, a1);
        }
    }

    private static void axialRing(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float ux, float uy, float uz,
                                  float wx, float wy, float wz,
                                  float rInner, float rOuter, int segments, float rot,
                                  float[] col, float alphaInner, float alphaOuter) {
        if (rOuter <= rInner || segments < 3) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float prevCos = Mth.cos(rot);
        float prevSin = Mth.sin(rot);
        for (int i = 1; i <= segments; i++) {
            float a = rot + TAU * i / segments;
            float ca = Mth.cos(a);
            float sa = Mth.sin(a);

            float ox0 = cx + (ux * prevCos + wx * prevSin) * rOuter;
            float oy0 = cy + (uy * prevCos + wy * prevSin) * rOuter;
            float oz0 = cz + (uz * prevCos + wz * prevSin) * rOuter;
            float ox1 = cx + (ux * ca + wx * sa) * rOuter;
            float oy1 = cy + (uy * ca + wy * sa) * rOuter;
            float oz1 = cz + (uz * ca + wz * sa) * rOuter;
            float ix0 = cx + (ux * prevCos + wx * prevSin) * rInner;
            float iy0 = cy + (uy * prevCos + wy * prevSin) * rInner;
            float iz0 = cz + (uz * prevCos + wz * prevSin) * rInner;
            float ix1 = cx + (ux * ca + wx * sa) * rInner;
            float iy1 = cy + (uy * ca + wy * sa) * rInner;
            float iz1 = cz + (uz * ca + wz * sa) * rInner;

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

    private static void planeLine(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float ux, float uy, float uz,
                                  float wx, float wy, float wz,
                                  float px1, float py1, float px2, float py2,
                                  float hw, float[] col, float a1, float a2) {
        float ddx = px2 - px1;
        float ddy = py2 - py1;
        float len = (float) Math.sqrt(ddx * ddx + ddy * ddy);
        if (len < 1.0e-6f) {
            return;
        }
        float nx = -ddy / len * hw;
        float ny = ddx / len * hw;

        float r = col[0], g = col[1], bl = col[2];
        float a1u = px1 + nx, a1w = py1 + ny;
        float a2u = px1 - nx, a2w = py1 - ny;
        float b1u = px2 + nx, b1w = py2 + ny;
        float b2u = px2 - nx, b2w = py2 - ny;

        float ax1 = cx + ux * a1u + wx * a1w, ay1 = cy + uy * a1u + wy * a1w, az1 = cz + uz * a1u + wz * a1w;
        float ax2 = cx + ux * a2u + wx * a2w, ay2 = cy + uy * a2u + wy * a2w, az2 = cz + uz * a2u + wz * a2w;
        float bx1 = cx + ux * b1u + wx * b1w, by1 = cy + uy * b1u + wy * b1w, bz1 = cz + uz * b1u + wz * b1w;
        float bx2 = cx + ux * b2u + wx * b2w, by2 = cy + uy * b2u + wy * b2w, bz2 = cz + uz * b2u + wz * b2w;

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx1, by1, bz1).color(r, g, bl, a2).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();
        b.vertex(m, ax2, ay2, az2).color(r, g, bl, a1).endVertex();
    }

    // 展开方向取刀身正交基，不用世界 X/Z：刀身可以指向任意方向，剑竖直时世界轴会退化
    private static void crossQuadAlong(BufferBuilder b, Matrix4f m,
                                       float x1, float y1, float z1,
                                       float x2, float y2, float z2,
                                       float hw,
                                       float ux, float uy, float uz,
                                       float wx, float wy, float wz,
                                       float[] col, float a1, float a2) {
        if (a1 <= 0.002f && a2 <= 0.002f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        quad(b, m,
                x1 - ux * hw, y1 - uy * hw, z1 - uz * hw,
                x1 + ux * hw, y1 + uy * hw, z1 + uz * hw,
                x2 + ux * hw, y2 + uy * hw, z2 + uz * hw,
                x2 - ux * hw, y2 - uy * hw, z2 - uz * hw,
                r, g, bl, a1, a2);
        quad(b, m,
                x1 - wx * hw, y1 - wy * hw, z1 - wz * hw,
                x1 + wx * hw, y1 + wy * hw, z1 + wz * hw,
                x2 + wx * hw, y2 + wy * hw, z2 + wz * hw,
                x2 - wx * hw, y2 - wy * hw, z2 - wz * hw,
                r, g, bl, a1, a2);
    }

    private static void quad(BufferBuilder b, Matrix4f m,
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
}
