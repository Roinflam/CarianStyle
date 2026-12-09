package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.client.RenderLevelStageEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.joml.Matrix4f;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 圆形光环和 EntityUtil.getNearbyEntities 的判定一致（实体中心落在水平圆内）；方形那套留给还在按 AABB.inflate 判定的效果，目前没有光环用。
// 用普通 alpha 混合不用叠加：叠加在亮的地面上会加到接近白色，看不出颜色。
// 半径只随出现、消失动画变，呼吸只动亮度，边界要始终对得上效果范围。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class AuraGroundRenderer {

    // 和 AuraScanner.SCAN_RANGE 取同值，扫描器只出这个范围内的光环；要看得更远两边一起调
    private static final double RENDER_CULL = 48.0;
    private static final float Y_OFFSET = 0.02f;

    // 用差值不直接用 currentTimeMillis：1.7e12 超出 float 精度，逐帧算出来一样，动画不动。
    // 也不用 gameTime 取模：回绕那一帧 now - appearTime 是个大负数，还激活着的光环会一直不可见。
    private static final long START_MILLIS = System.currentTimeMillis();

    private static final float MILLIS_PER_TICK = 50.0f;

    // 近似碰撞箱相交多出来的生效宽度：玩家半宽约 0.3，多数生物 0.4~0.5，取折中
    private static final double EDGE_MARGIN = 0.5;

    // 填充盘是低 alpha 渐变、没有描边，多边形化最不显，下限可以比环低
    private static final int FILL_SEGMENTS_MIN = 16;

    // 光环半径可达 16 格（圣域），24 段时偏离真圆约 14cm，削减生效的距离上看不出；再低就有棱角
    private static final int RING_SEGMENTS_MIN = 24;

    private static final float SPARKLE_KEEP_THRESHOLD = 0.45f;

    private static final float COMET_KEEP_THRESHOLD = 0.5f;

    private static final float SQUARE_FILL_ALPHA = 0.13f;
    private static final float CIRCLE_FILL_ALPHA_CENTER = 0.02f;
    private static final float CIRCLE_FILL_ALPHA_RIM = 0.16f;

    private static final float CORE_ALPHA = 0.85f;
    private static final float GLOW_ALPHA = 0.32f;
    private static final float GLOW_SPREAD = 0.50f;
    private static final float CORE_HALF = 0.07f;
    private static final float CORE_BRIGHTEN = 0.22f;

    private static final float RUNE_ALPHA = 0.5f;

    private static final float CORNER_ALPHA = 0.85f;
    private static final float CORNER_SIZE = 0.20f;
    private static final float CORNER_CHASE_SPEED = 0.12f;

    private static final float RIPPLE_PERIOD_TICKS = 55.0f;
    private static final int RIPPLE_COUNT = 2;
    private static final float RIPPLE_ALPHA = 0.42f;
    private static final float RIPPLE_HALF_WIDTH = 0.045f;

    private static final float COMET_PERIOD_TICKS = 70.0f;
    private static final int COMET_COUNT = 2;
    private static final float COMET_ALPHA = 0.9f;
    private static final float COMET_SIZE = 0.22f;
    private static final int COMET_TRAIL = 3;
    private static final float COMET_TRAIL_STEP = 0.012f;

    private static final float RUNE_SPEED = 0.030f;
    private static final float PULSE_SPEED = 0.075f;
    private static final float APPEAR_TICKS = 6.0f;
    private static final float FADE_TICKS = 7.0f;

    private static final float HALF_PI = (float) (Math.PI / 2.0);

    // 颜色来自 AuraInfo 的运行时字段，没法像别的渲染器那样预解包成常量。
    // 写进去就马上取走 r/g/b，不跨调用留；要同时拿两组颜色就另开一个缓冲。
    private static final float[] SCRATCH = new float[VisualColor.RGB];

    private static final double[] PERIMETER_XZ = new double[2];

    private AuraGroundRenderer() {
    }

    private static final Map<Long, AuraState> STATE = new HashMap<>();

    // 存最近一次的渲染参数和坐标，光环离开扫描结果、实体卸载以后也能在原地播完淡出
    private static final class AuraState {
        float appearTime;
        // <0 表示还没开始淡出
        float fadeStart = -1f;
        // frameId 从 0 起，初值 -1 不会和真实帧号撞上
        int lastSeenFrame = -1;
        int entityId;
        int serialId;
        int color;
        double nominalRadius;
        AuraDisplayRegistry.AuraShape shape;
        double lastX;
        double lastY;
        double lastZ;
    }

    // 槽位下一帧会被复写，内容只能在同一次 onRenderLevel 里用，不能跨帧留引用
    private static final class PreparedSlot {
        int serialId;
        double rx;
        double ry;
        double rz;
        int color;
        double radius;
        AuraDisplayRegistry.AuraShape shape;
        double alpha;
        float detail;
    }

    // 只增不减：同屏光环峰值也就几十个，留着比反复伸缩划算
    private static final List<PreparedSlot> PREPARED_POOL = new ArrayList<>();

    private static int preparedCount = 0;

    private static PreparedSlot obtainPrepared() {
        if (preparedCount < PREPARED_POOL.size()) {
            return PREPARED_POOL.get(preparedCount++);
        }
        PreparedSlot slot = new PreparedSlot();
        PREPARED_POOL.add(slot);
        preparedCount++;
        return slot;
    }

    private static long key(int entityId, int serialId) {
        return ((long) entityId << 16) | (serialId & 0xFFFFL);
    }

    private static float currentTime() {
        return (System.currentTimeMillis() - START_MILLIS) / MILLIS_PER_TICK;
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 开关要判断在实体查询和几何计算之前，放进循环里就只省掉了绘制
        if (!VisualToggle.isEnabled(VisualEffectType.AURA_GROUND)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        // 离开世界要在取共享缓冲之前处理：那一帧共享批次不会开，排在判空后面的话淡出状态会留到下次进世界，
        // 和新的实体网络 id 撞上就会闪一两帧错的光环
        if (mc.level == null) {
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

        List<AuraScanner.ActiveAura> auras = AuraScanner.getActiveAuras();
        float now = currentTime();
        // VisualBatch 在同一阶段的 HIGHEST 里自增帧号，这里是 NORMAL，读到的一定是本帧的
        int frameId = VisualBatch.frameId();

        for (AuraScanner.ActiveAura aura : auras) {
            long k = key(aura.entityId(), aura.serialId());
            AuraState st = STATE.get(k);
            if (st == null) {
                st = new AuraState();
                st.appearTime = now;
                STATE.put(k, st);
            }
            st.fadeStart = -1f;
            st.lastSeenFrame = frameId;
            st.entityId = aura.entityId();
            st.serialId = aura.serialId();
            st.color = aura.color();
            st.nominalRadius = aura.radius();
            st.shape = aura.shape();
        }

        for (Map.Entry<Long, AuraState> e : STATE.entrySet()) {
            AuraState st = e.getValue();
            if (st.fadeStart < 0f && st.lastSeenFrame != frameId) {
                st.fadeStart = now;
            }
        }

        preparedCount = 0;
        Iterator<Map.Entry<Long, AuraState>> it = STATE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, AuraState> entry = it.next();
            AuraState st = entry.getValue();

            float radiusFactor;
            float animAlpha;
            if (st.fadeStart < 0f) {
                float p = clamp01((now - st.appearTime) / APPEAR_TICKS);
                float eased = easeOutCubic(p);
                radiusFactor = eased;
                animAlpha = eased;
            } else {
                float p = clamp01((now - st.fadeStart) / FADE_TICKS);
                if (p >= 1f) {
                    it.remove();
                    continue;
                }
                float v = 1f - p;
                radiusFactor = 0.75f + 0.25f * v;
                animAlpha = v;
            }

            if (animAlpha <= 0.01f || radiusFactor <= 0.02f) {
                continue;
            }

            double wx, wy, wz;
            Entity ent = mc.level.getEntity(st.entityId);
            if (ent != null && ent.isAlive()) {
                wx = ent.getX();
                wy = ent.getY();
                wz = ent.getZ();
                st.lastX = wx;
                st.lastY = wy;
                st.lastZ = wz;
            } else {
                wx = st.lastX;
                wy = st.lastY;
                wz = st.lastZ;
            }

            double dx = wx - cam.x;
            double dy = wy - cam.y;
            double dz = wz - cam.z;
            double distSqr = dx * dx + dy * dy + dz * dz;
            if (distSqr > RENDER_CULL * RENDER_CULL) {
                continue;
            }

            // 圆形不吸附，要和生效判定的精确坐标对上
            double px, pz;
            if (st.shape == AuraDisplayRegistry.AuraShape.SQUARE) {
                px = Math.floor(wx) + 0.5;
                pz = Math.floor(wz) + 0.5;
            } else {
                px = wx;
                pz = wz;
            }

            double radius = st.nominalRadius * radiusFactor;

            // detail 按到圈边的距离取，不按到圈心：圣域半径 16 大于 FULL_DETAIL_RANGE(12)，
            // 按圈心算的话人站在圈内边缘会被当成远处削掉，可发光的边就在脚边
            double edgeDist = Math.max(0.0, Math.sqrt(distSqr) - radius);
            float detail = VisualLod.detail(edgeDist * edgeDist);
            // 不登记会让全局 crowdFactor 偏低，接了 LOD 的实体渲染器团战时削得不够
            VisualLod.countInstance();

            PreparedSlot slot = obtainPrepared();
            slot.serialId = st.serialId;
            slot.rx = px - cam.x;
            slot.ry = wy - cam.y + Y_OFFSET;
            slot.rz = pz - cam.z;
            slot.color = st.color;
            slot.radius = radius;
            slot.shape = st.shape;
            slot.alpha = animAlpha;
            slot.detail = detail;
        }

        if (preparedCount == 0) {
            return;
        }

        Matrix4f matrix = VisualBatch.matrix();
        float pulse = 0.90f + 0.10f * Mth.sin(now * PULSE_SPEED);

        for (int i = 0; i < preparedCount; i++) {
            PreparedSlot p = PREPARED_POOL.get(i);
            if (p.shape == AuraDisplayRegistry.AuraShape.SQUARE) {
                drawSquare(builder, matrix, p, now, pulse);
            } else {
                drawCircle(builder, matrix, p, now, pulse);
            }
        }
    }

    private static void drawSquare(BufferBuilder b, Matrix4f m, PreparedSlot p, float now, float pulse) {
        VisualColor.unpackInto(SCRATCH, p.color);
        float cr = SCRATCH[0];
        float cg = SCRATCH[1];
        float cb = SCRATCH[2];

        VisualColor.unpackInto(SCRATCH, brighten(p.color, CORE_BRIGHTEN));
        float lr = SCRATCH[0];
        float lg = SCRATCH[1];
        float lb = SCRATCH[2];

        float a = (float) p.alpha;
        double half = p.radius + EDGE_MARGIN;

        addSquareFill(b, m, p.rx, p.ry, p.rz, half, cr, cg, cb, SQUARE_FILL_ALPHA * a * pulse);

        addSquareEdges(b, m, p.rx, p.ry, p.rz, half, half + GLOW_SPREAD,
                cr, cg, cb, GLOW_ALPHA * a * pulse, 0f);
        addSquareEdges(b, m, p.rx, p.ry, p.rz, half - GLOW_SPREAD * 0.6, half,
                cr, cg, cb, 0f, GLOW_ALPHA * 0.75f * a * pulse);
        addSquareEdges(b, m, p.rx, p.ry, p.rz, half - CORE_HALF, half + CORE_HALF,
                lr, lg, lb, CORE_ALPHA * a * pulse, CORE_ALPHA * a * pulse);

        if (VisualLod.keepLayer(p.detail, SPARKLE_KEEP_THRESHOLD)) {
            for (int i = 0; i < 4; i++) {
                float phase = now * CORNER_CHASE_SPEED - i * HALF_PI;
                float k = 0.55f + 0.45f * Mth.sin(phase);
                double sx = ((i == 0 || i == 3) ? -half : half);
                double sz = ((i < 2) ? -half : half);
                addSpark(b, m, p.rx + sx, p.ry, p.rz + sz, CORNER_SIZE * (0.75f + 0.5f * k),
                        lr, lg, lb, CORNER_ALPHA * a * k);
            }
        }

        int rippleCount = VisualLod.scale(RIPPLE_COUNT, p.detail);
        for (int i = 0; i < rippleCount; i++) {
            float t = frac((now / RIPPLE_PERIOD_TICKS) + (float) i / rippleCount);
            double r = half * t;
            if (r <= 0.05) {
                continue;
            }
            float fade = Mth.sin((float) (t * Math.PI));
            addSquareEdges(b, m, p.rx, p.ry, p.rz, r - RIPPLE_HALF_WIDTH, r + RIPPLE_HALF_WIDTH,
                    cr, cg, cb, RIPPLE_ALPHA * a * fade, RIPPLE_ALPHA * a * fade);
        }

        if (VisualLod.keepLayer(p.detail, COMET_KEEP_THRESHOLD)) {
            double perimeter = 8.0 * half;
            for (int i = 0; i < COMET_COUNT; i++) {
                float base = frac((now / COMET_PERIOD_TICKS) + (float) i / COMET_COUNT);
                for (int t = 0; t < COMET_TRAIL; t++) {
                    float tp = frac(base - t * COMET_TRAIL_STEP);
                    perimeterPoint(half, tp * perimeter);
                    float fade = 1f - (float) t / COMET_TRAIL;
                    addSpark(b, m, p.rx + PERIMETER_XZ[0], p.ry, p.rz + PERIMETER_XZ[1],
                            COMET_SIZE * fade, lr, lg, lb, COMET_ALPHA * a * fade * fade);
                }
            }
        }
    }

    private static void perimeterPoint(double half, double dist) {
        double side = 2.0 * half;
        if (dist < side) {
            PERIMETER_XZ[0] = -half + dist;
            PERIMETER_XZ[1] = -half;
        } else if (dist < side * 2) {
            PERIMETER_XZ[0] = half;
            PERIMETER_XZ[1] = -half + (dist - side);
        } else if (dist < side * 3) {
            PERIMETER_XZ[0] = half - (dist - side * 2);
            PERIMETER_XZ[1] = half;
        } else {
            PERIMETER_XZ[0] = -half;
            PERIMETER_XZ[1] = half - (dist - side * 3);
        }
    }

    private static void addSquareEdges(BufferBuilder b, Matrix4f m, double cx, double cy, double cz,
                                       double rInner, double rOuter,
                                       float r, float g, float bl,
                                       float alphaOuter, float alphaInner) {
        if (rOuter <= rInner) {
            return;
        }
        addEdgeStrip(b, m, cx - rOuter, cy, cz - rOuter, cx + rOuter, cy, cz - rOuter,
                cx + rInner, cy, cz - rInner, cx - rInner, cy, cz - rInner, r, g, bl, alphaOuter, alphaInner);
        addEdgeStrip(b, m, cx + rOuter, cy, cz - rOuter, cx + rOuter, cy, cz + rOuter,
                cx + rInner, cy, cz + rInner, cx + rInner, cy, cz - rInner, r, g, bl, alphaOuter, alphaInner);
        addEdgeStrip(b, m, cx + rOuter, cy, cz + rOuter, cx - rOuter, cy, cz + rOuter,
                cx - rInner, cy, cz + rInner, cx + rInner, cy, cz + rInner, r, g, bl, alphaOuter, alphaInner);
        addEdgeStrip(b, m, cx - rOuter, cy, cz + rOuter, cx - rOuter, cy, cz - rOuter,
                cx - rInner, cy, cz - rInner, cx - rInner, cy, cz + rInner, r, g, bl, alphaOuter, alphaInner);
    }

    private static void addEdgeStrip(BufferBuilder b, Matrix4f m,
                                     double o1x, double o1y, double o1z,
                                     double o2x, double o2y, double o2z,
                                     double i2x, double i2y, double i2z,
                                     double i1x, double i1y, double i1z,
                                     float r, float g, float bl,
                                     float alphaOuter, float alphaInner) {
        b.vertex(m, (float) o1x, (float) o1y, (float) o1z).color(r, g, bl, alphaOuter).endVertex();
        b.vertex(m, (float) o2x, (float) o2y, (float) o2z).color(r, g, bl, alphaOuter).endVertex();
        b.vertex(m, (float) i2x, (float) i2y, (float) i2z).color(r, g, bl, alphaInner).endVertex();

        b.vertex(m, (float) o1x, (float) o1y, (float) o1z).color(r, g, bl, alphaOuter).endVertex();
        b.vertex(m, (float) i2x, (float) i2y, (float) i2z).color(r, g, bl, alphaInner).endVertex();
        b.vertex(m, (float) i1x, (float) i1y, (float) i1z).color(r, g, bl, alphaInner).endVertex();
    }

    private static void addSpark(BufferBuilder b, Matrix4f m, double cx, double cy, double cz,
                                 float size, float r, float g, float bl, float alpha) {
        if (alpha <= 0.004f || size <= 1.0e-4f) {
            return;
        }
        double p0x = cx, p0z = cz - size;
        double p1x = cx + size, p1z = cz;
        double p2x = cx, p2z = cz + size;
        double p3x = cx - size, p3z = cz;

        sparkTri(b, m, cx, cy, cz, p0x, p0z, p1x, p1z, r, g, bl, alpha);
        sparkTri(b, m, cx, cy, cz, p1x, p1z, p2x, p2z, r, g, bl, alpha);
        sparkTri(b, m, cx, cy, cz, p2x, p2z, p3x, p3z, r, g, bl, alpha);
        sparkTri(b, m, cx, cy, cz, p3x, p3z, p0x, p0z, r, g, bl, alpha);
    }

    private static void sparkTri(BufferBuilder b, Matrix4f m,
                                 double cx, double cy, double cz,
                                 double ax, double az, double bx, double bz,
                                 float r, float g, float bl, float alpha) {
        b.vertex(m, (float) cx, (float) cy, (float) cz).color(r, g, bl, alpha).endVertex();
        b.vertex(m, (float) ax, (float) cy, (float) az).color(r, g, bl, 0f).endVertex();
        b.vertex(m, (float) bx, (float) cy, (float) bz).color(r, g, bl, 0f).endVertex();
    }

    private static void addSquareFill(BufferBuilder b, Matrix4f m, double cx, double cy, double cz,
                                      double half, float r, float g, float bl, float alpha) {
        if (alpha <= 0.004f) {
            return;
        }
        double x0 = cx - half, x1 = cx + half;
        double z0 = cz - half, z1 = cz + half;

        b.vertex(m, (float) x0, (float) cy, (float) z0).color(r, g, bl, alpha).endVertex();
        b.vertex(m, (float) x1, (float) cy, (float) z0).color(r, g, bl, alpha).endVertex();
        b.vertex(m, (float) x1, (float) cy, (float) z1).color(r, g, bl, alpha).endVertex();

        b.vertex(m, (float) x0, (float) cy, (float) z0).color(r, g, bl, alpha).endVertex();
        b.vertex(m, (float) x1, (float) cy, (float) z1).color(r, g, bl, alpha).endVertex();
        b.vertex(m, (float) x0, (float) cy, (float) z1).color(r, g, bl, alpha).endVertex();
    }

    private static void drawCircle(BufferBuilder b, Matrix4f m, PreparedSlot p, float now, float pulse) {
        VisualColor.unpackInto(SCRATCH, p.color);
        float cr = SCRATCH[0];
        float cg = SCRATCH[1];
        float cb = SCRATCH[2];

        VisualColor.unpackInto(SCRATCH, brighten(p.color, CORE_BRIGHTEN));
        float lr = SCRATCH[0];
        float lg = SCRATCH[1];
        float lb = SCRATCH[2];

        float a = (float) p.alpha;
        double radius = p.radius;

        int fillSeg = fillSegments(radius, p.detail);
        int ringSeg = ringSegments(radius, p.detail);

        addGradientDisc(b, m, p.rx, p.ry, p.rz, radius, fillSeg, cr, cg, cb,
                CIRCLE_FILL_ALPHA_CENTER * a * pulse, CIRCLE_FILL_ALPHA_RIM * a * pulse);

        addBand(b, m, p.rx, p.ry, p.rz, radius, radius + GLOW_SPREAD, ringSeg,
                cr, cg, cb, GLOW_ALPHA * a * pulse, 0f);
        addBand(b, m, p.rx, p.ry, p.rz, radius - GLOW_SPREAD * 0.6, radius, ringSeg,
                cr, cg, cb, 0f, GLOW_ALPHA * 0.75f * a * pulse);
        addBand(b, m, p.rx, p.ry, p.rz, radius - CORE_HALF, radius + CORE_HALF, ringSeg,
                lr, lg, lb, CORE_ALPHA * a * pulse, CORE_ALPHA * a * pulse);

        addRunes(b, m, p.rx, p.ry, p.rz, radius, now, cr, cg, cb, RUNE_ALPHA * a * pulse, p.detail);

        drawRuneMotif(b, m, p, now, pulse, cr, cg, cb, lr, lg, lb, a);

        int rippleCount = VisualLod.scale(RIPPLE_COUNT, p.detail);
        for (int i = 0; i < rippleCount; i++) {
            float t = frac((now / RIPPLE_PERIOD_TICKS) + (float) i / rippleCount);
            double r = radius * t;
            if (r <= 0.05) {
                continue;
            }
            float fade = Mth.sin((float) (t * Math.PI));
            addBand(b, m, p.rx, p.ry, p.rz, r - RIPPLE_HALF_WIDTH, r + RIPPLE_HALF_WIDTH, ringSeg,
                    cr, cg, cb, RIPPLE_ALPHA * a * fade, RIPPLE_ALPHA * a * fade);
        }

        if (VisualLod.keepLayer(p.detail, COMET_KEEP_THRESHOLD)) {
            for (int i = 0; i < COMET_COUNT; i++) {
                float base = frac((now / COMET_PERIOD_TICKS) + (float) i / COMET_COUNT);
                for (int t = 0; t < COMET_TRAIL; t++) {
                    float tp = frac(base - t * COMET_TRAIL_STEP);
                    double ang = tp * Math.PI * 2.0;
                    double sx = Math.cos(ang) * radius;
                    double sz = Math.sin(ang) * radius;
                    float fade = 1f - (float) t / COMET_TRAIL;
                    addSpark(b, m, p.rx + sx, p.ry, p.rz + sz, COMET_SIZE * fade,
                            lr, lg, lb, COMET_ALPHA * a * fade * fade);
                }
            }
        }
    }

    private static void addGradientDisc(BufferBuilder b, Matrix4f m, double cx, double cy, double cz,
                                        double radius, int segments,
                                        float r, float g, float bl,
                                        float alphaCenter, float alphaRim) {
        if (radius <= 0 || (alphaCenter <= 0.004f && alphaRim <= 0.004f)) {
            return;
        }
        for (int i = 0; i < segments; i++) {
            double a0 = (Math.PI * 2.0 * i) / segments;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segments;
            double x0 = cx + Math.cos(a0) * radius;
            double z0 = cz + Math.sin(a0) * radius;
            double x1 = cx + Math.cos(a1) * radius;
            double z1 = cz + Math.sin(a1) * radius;

            b.vertex(m, (float) cx, (float) cy, (float) cz).color(r, g, bl, alphaCenter).endVertex();
            b.vertex(m, (float) x0, (float) cy, (float) z0).color(r, g, bl, alphaRim).endVertex();
            b.vertex(m, (float) x1, (float) cy, (float) z1).color(r, g, bl, alphaRim).endVertex();
        }
    }

    private static void addBand(BufferBuilder b, Matrix4f m, double cx, double cy, double cz,
                                double rInner, double rOuter, int segments,
                                float r, float g, float bl,
                                float alphaOuter, float alphaInner) {
        if (rOuter <= rInner || rOuter <= 0) {
            return;
        }
        double ri = Math.max(0.0, rInner);
        for (int i = 0; i < segments; i++) {
            double a0 = (Math.PI * 2.0 * i) / segments;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segments;
            double c0 = Math.cos(a0), s0 = Math.sin(a0);
            double c1 = Math.cos(a1), s1 = Math.sin(a1);

            double ox0 = cx + c0 * rOuter, oz0 = cz + s0 * rOuter;
            double ox1 = cx + c1 * rOuter, oz1 = cz + s1 * rOuter;
            double ix0 = cx + c0 * ri, iz0 = cz + s0 * ri;
            double ix1 = cx + c1 * ri, iz1 = cz + s1 * ri;

            b.vertex(m, (float) ox0, (float) cy, (float) oz0).color(r, g, bl, alphaOuter).endVertex();
            b.vertex(m, (float) ox1, (float) cy, (float) oz1).color(r, g, bl, alphaOuter).endVertex();
            b.vertex(m, (float) ix1, (float) cy, (float) iz1).color(r, g, bl, alphaInner).endVertex();

            b.vertex(m, (float) ox0, (float) cy, (float) oz0).color(r, g, bl, alphaOuter).endVertex();
            b.vertex(m, (float) ix1, (float) cy, (float) iz1).color(r, g, bl, alphaInner).endVertex();
            b.vertex(m, (float) ix0, (float) cy, (float) iz0).color(r, g, bl, alphaInner).endVertex();
        }
    }

    // 刻度角度是均布的，削减时按步长抽，不能只画前 N 个，不然整圈只剩一段弧上有刻度
    private static void addRunes(BufferBuilder b, Matrix4f m, double cx, double cy, double cz,
                                 double radius, float now,
                                 float r, float g, float bl, float alpha, float detail) {
        if (alpha <= 0.004f) {
            return;
        }
        final int total = 40;
        double rot = now * RUNE_SPEED;
        double rIn = radius + 0.10;
        double rOut = radius + 0.34;
        double halfW = 0.030;

        int drawn = VisualLod.scale(total, detail);
        int step = Math.max(1, total / drawn);

        for (int i = 0; i < total; i += step) {
            double ang = rot + (Math.PI * 2.0 * i) / total;
            double ca = Math.cos(ang), sa = Math.sin(ang);
            double px = -sa * halfW, pz = ca * halfW;

            double ax = cx + ca * rIn, az = cz + sa * rIn;
            double bx = cx + ca * rOut, bz = cz + sa * rOut;

            b.vertex(m, (float) (ax + px), (float) cy, (float) (az + pz)).color(r, g, bl, alpha).endVertex();
            b.vertex(m, (float) (bx + px), (float) cy, (float) (bz + pz)).color(r, g, bl, 0f).endVertex();
            b.vertex(m, (float) (bx - px), (float) cy, (float) (bz - pz)).color(r, g, bl, 0f).endVertex();

            b.vertex(m, (float) (ax + px), (float) cy, (float) (az + pz)).color(r, g, bl, alpha).endVertex();
            b.vertex(m, (float) (bx - px), (float) cy, (float) (bz - pz)).color(r, g, bl, 0f).endVertex();
            b.vertex(m, (float) (ax - px), (float) cy, (float) (az - pz)).color(r, g, bl, alpha).endVertex();
        }
    }

    private static float easeOutCubic(float t) {
        float inv = 1f - t;
        return 1f - inv * inv * inv;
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

    private static int brighten(int rgb, float f) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        r = Math.round(r + (255 - r) * f);
        g = Math.round(g + (255 - g) * f);
        b = Math.round(b + (255 - b) * f);
        return (r << 16) | (g << 8) | b;
    }

    private static int fillSegments(double radius) {
        return (int) Mth.clamp(Math.round(radius * 3.0) + 12, 16, 48);
    }

    private static int fillSegments(double radius, float detail) {
        return VisualLod.scaleSegments(fillSegments(radius), FILL_SEGMENTS_MIN, detail);
    }

    private static int ringSegments(double radius) {
        return (int) Mth.clamp(Math.round(radius * 4.0) + 16, 24, 72);
    }

    private static int ringSegments(double radius, float detail) {
        return VisualLod.scaleSegments(ringSegments(radius), RING_SEGMENTS_MIN, detail);
    }

    // 每个光环一套图案，不靠颜色也能分清脚下是哪个，色觉障碍和几个光环叠在一起时都用得上
    private enum RuneStyle {
        CARIAN,
        WARD,
        COSMIC,
        HOLY,
        PLAIN
    }

    private static RuneStyle styleFor(int serialId) {
        if (serialId == CarianStyleAuraDisplays.TERRA_MAGICA) {
            return RuneStyle.CARIAN;
        }
        if (serialId == CarianStyleAuraDisplays.TOPPS_STAND) {
            return RuneStyle.WARD;
        }
        if (serialId == CarianStyleAuraDisplays.REGRESSIVE_PRINCIPLE) {
            return RuneStyle.COSMIC;
        }
        if (serialId == CarianStyleAuraDisplays.HOLY_GROUND) {
            return RuneStyle.HOLY;
        }
        return RuneStyle.PLAIN;
    }

    // 星形、多边形不削：顶点没几个，却是认出是哪个光环的唯一依据。
    // 角度均布的射线、栅条、断环、芒尖按步长抽，截断会缺一块；光点装饰整层跳过。
    private static void drawRuneMotif(BufferBuilder b, Matrix4f m, PreparedSlot p, float now, float pulse,
                                      float cr, float cg, float cb,
                                      float lr, float lg, float lb, float a) {
        switch (styleFor(p.serialId)) {
            case CARIAN:
                motifCarian(b, m, p, now, pulse, cr, cg, cb, lr, lg, lb, a);
                break;
            case WARD:
                motifWard(b, m, p, now, pulse, cr, cg, cb, lr, lg, lb, a);
                break;
            case COSMIC:
                motifCosmic(b, m, p, now, pulse, cr, cg, cb, lr, lg, lb, a);
                break;
            case HOLY:
                motifHoly(b, m, p, now, pulse, cr, cg, cb, lr, lg, lb, a);
                break;
            case PLAIN:
            default:
                break;
        }
    }

    private static void motifCarian(BufferBuilder b, Matrix4f m, PreparedSlot p, float now, float pulse,
                                    float cr, float cg, float cb,
                                    float lr, float lg, float lb, float a) {
        double rot = now * RUNE_SPEED * 0.8;
        double hexR = p.radius * 0.55;
        double starR = p.radius * 0.72;
        double halfW = Math.max(0.030, p.radius * 0.010);
        float alpha = 0.55f * a * pulse;

        addPolygonRing(b, m, p.rx, p.ry, p.rz, hexR, 6, rot, halfW, cr, cg, cb, alpha);
        addStarPolygon(b, m, p.rx, p.ry, p.rz, starR, 6, 2, -rot * 1.15, halfW,
                lr, lg, lb, alpha * 1.25f);

        if (VisualLod.keepLayer(p.detail, SPARKLE_KEEP_THRESHOLD)) {
            for (int i = 0; i < 6; i++) {
                double ang = -rot * 1.15 + (Math.PI * 2.0 * i) / 6.0;
                double sx = Math.cos(ang) * starR;
                double sz = Math.sin(ang) * starR;
                float tw = 0.5f + 0.5f * Mth.sin(now * 0.18f + i * 1.7f);
                addSpark(b, m, p.rx + sx, p.ry, p.rz + sz,
                        (float) (p.radius * 0.045) * (0.7f + 0.6f * tw),
                        lr, lg, lb, 0.75f * a * tw);
            }
        }
    }

    private static void motifWard(BufferBuilder b, Matrix4f m, PreparedSlot p, float now, float pulse,
                                  float cr, float cg, float cb,
                                  float lr, float lg, float lb, float a) {
        double rot = now * RUNE_SPEED * 0.9;
        double rOuter = p.radius * 0.78;
        double rInner = p.radius * 0.52;
        double halfW = Math.max(0.035, p.radius * 0.012);
        float alpha = 0.5f * a * pulse;
        int ringSeg = ringSegments(p.radius, p.detail);

        // 内外弧段数不同，不然两层看着转速一样
        addDashedRing(b, m, p.rx, p.ry, p.rz, rOuter, 8, 0.62, rot, halfW,
                cr, cg, cb, alpha, ringSeg, p.detail);
        addDashedRing(b, m, p.rx, p.ry, p.rz, rInner, 6, 0.55, -rot * 1.3, halfW,
                lr, lg, lb, alpha * 1.15f, ringSeg, p.detail);

        final int bars = 12;
        int drawnBars = VisualLod.scale(bars, p.detail);
        int barStep = Math.max(1, bars / drawnBars);
        for (int i = 0; i < bars; i += barStep) {
            double ang = rot * 0.5 + (Math.PI * 2.0 * i) / bars;
            double ca = Math.cos(ang), sa = Math.sin(ang);
            float k = 0.45f + 0.55f * Mth.sin(now * 0.13f + i * 0.9f);
            addLine(b, m,
                    p.rx + ca * rInner, p.ry, p.rz + sa * rInner,
                    p.rx + ca * rOuter, p.ry, p.rz + sa * rOuter,
                    halfW * 0.8, cr, cg, cb, alpha * k, alpha * k * 0.35f);
        }
    }

    private static void motifCosmic(BufferBuilder b, Matrix4f m, PreparedSlot p, float now, float pulse,
                                    float cr, float cg, float cb,
                                    float lr, float lg, float lb, float a) {
        double rot = now * RUNE_SPEED * 0.6;
        double halfW = Math.max(0.028, p.radius * 0.009);
        float alpha = 0.45f * a * pulse;

        addRays(b, m, p.rx, p.ry, p.rz, p.radius * 0.20, p.radius * 0.80, p.radius * 0.55,
                12, rot, halfW, cr, cg, cb, alpha, p.detail);

        if (VisualLod.keepLayer(p.detail, SPARKLE_KEEP_THRESHOLD)) {
            addStarField(b, m, p.rx, p.ry, p.rz, p.radius, now, lr, lg, lb, 0.7f * a, p.detail);
        }
    }

    private static void motifHoly(BufferBuilder b, Matrix4f m, PreparedSlot p, float now, float pulse,
                                  float cr, float cg, float cb,
                                  float lr, float lg, float lb, float a) {
        double rot = now * RUNE_SPEED * 0.5;
        double halfW = Math.max(0.032, p.radius * 0.010);
        float alpha = 0.5f * a * pulse;

        addRays(b, m, p.rx, p.ry, p.rz, p.radius * 0.26, p.radius * 0.86, p.radius * 0.58,
                16, rot, halfW, cr, cg, cb, alpha, p.detail);

        // 竖长横短，不然看着像加号
        double armLong = p.radius * 0.42;
        double armShort = p.radius * 0.26;
        float crossAlpha = alpha * 1.4f;
        addLine(b, m, p.rx, p.ry, p.rz - armLong, p.rx, p.ry, p.rz + armLong * 0.62,
                halfW * 1.2, lr, lg, lb, crossAlpha, crossAlpha);
        addLine(b, m, p.rx - armShort, p.ry, p.rz - armLong * 0.30,
                p.rx + armShort, p.ry, p.rz - armLong * 0.30,
                halfW * 1.2, lr, lg, lb, crossAlpha, crossAlpha);

        if (VisualLod.keepLayer(p.detail, SPARKLE_KEEP_THRESHOLD)) {
            final int tips = 8;
            int drawnTips = VisualLod.scale(tips, p.detail);
            int tipStep = Math.max(1, tips / drawnTips);
            for (int i = 0; i < tips; i += tipStep) {
                // i×2：长芒在 addRays 的偶数下标上
                double ang = rot + (Math.PI * 2.0 * (i * 2)) / 16.0;
                double sx = Math.cos(ang) * p.radius * 0.86;
                double sz = Math.sin(ang) * p.radius * 0.86;
                float tw = 0.5f + 0.5f * Mth.sin(now * 0.15f + i * 1.3f);
                addSpark(b, m, p.rx + sx, p.ry, p.rz + sz,
                        (float) (p.radius * 0.040) * (0.7f + 0.6f * tw),
                        lr, lg, lb, 0.7f * a * tw);
            }
        }
    }

    private static void addLine(BufferBuilder b, Matrix4f m,
                                double x1, double y, double z1,
                                double x2, double y2, double z2,
                                double halfW, float r, float g, float bl,
                                float a1, float a2) {
        if (a1 <= 0.004f && a2 <= 0.004f) {
            return;
        }
        double dx = x2 - x1;
        double dz = z2 - z1;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0e-6) {
            return;
        }
        double nx = -dz / len * halfW;
        double nz = dx / len * halfW;

        b.vertex(m, (float) (x1 + nx), (float) y, (float) (z1 + nz)).color(r, g, bl, a1).endVertex();
        b.vertex(m, (float) (x2 + nx), (float) y2, (float) (z2 + nz)).color(r, g, bl, a2).endVertex();
        b.vertex(m, (float) (x2 - nx), (float) y2, (float) (z2 - nz)).color(r, g, bl, a2).endVertex();

        b.vertex(m, (float) (x1 + nx), (float) y, (float) (z1 + nz)).color(r, g, bl, a1).endVertex();
        b.vertex(m, (float) (x2 - nx), (float) y2, (float) (z2 - nz)).color(r, g, bl, a2).endVertex();
        b.vertex(m, (float) (x1 - nx), (float) y, (float) (z1 - nz)).color(r, g, bl, a1).endVertex();
    }

    private static void addPolygonRing(BufferBuilder b, Matrix4f m, double cx, double cy, double cz,
                                       double radius, int sides, double rot, double halfW,
                                       float r, float g, float bl, float alpha) {
        if (alpha <= 0.004f || sides < 3) {
            return;
        }
        for (int i = 0; i < sides; i++) {
            double a0 = rot + (Math.PI * 2.0 * i) / sides;
            double a1 = rot + (Math.PI * 2.0 * (i + 1)) / sides;
            addLine(b, m,
                    cx + Math.cos(a0) * radius, cy, cz + Math.sin(a0) * radius,
                    cx + Math.cos(a1) * radius, cy, cz + Math.sin(a1) * radius,
                    halfW, r, g, bl, alpha, alpha);
        }
    }

    private static void addStarPolygon(BufferBuilder b, Matrix4f m, double cx, double cy, double cz,
                                       double radius, int points, int skip, double rot, double halfW,
                                       float r, float g, float bl, float alpha) {
        if (alpha <= 0.004f || points < 3 || skip < 1) {
            return;
        }
        for (int i = 0; i < points; i++) {
            double a0 = rot + (Math.PI * 2.0 * i) / points;
            double a1 = rot + (Math.PI * 2.0 * ((i + skip) % points)) / points;
            addLine(b, m,
                    cx + Math.cos(a0) * radius, cy, cz + Math.sin(a0) * radius,
                    cx + Math.cos(a1) * radius, cy, cz + Math.sin(a1) * radius,
                    halfW, r, g, bl, alpha, alpha);
        }
    }

    private static void addRays(BufferBuilder b, Matrix4f m, double cx, double cy, double cz,
                                double rInner, double rLong, double rShort,
                                int count, double rot, double halfW,
                                float r, float g, float bl, float alpha, float detail) {
        if (alpha <= 0.004f) {
            return;
        }
        int drawn = VisualLod.scale(count, detail);
        int step = Math.max(1, count / drawn);
        // 步长必须为奇数，否则长短交替会被抽成"全长"或"全短"
        if ((step & 1) == 0) {
            step++;
        }
        for (int i = 0; i < count; i += step) {
            double ang = rot + (Math.PI * 2.0 * i) / count;
            double ca = Math.cos(ang), sa = Math.sin(ang);
            double rOut = ((i & 1) == 0) ? rLong : rShort;
            addLine(b, m,
                    cx + ca * rInner, cy, cz + sa * rInner,
                    cx + ca * rOut, cy, cz + sa * rOut,
                    halfW, r, g, bl, alpha, 0f);
        }
    }

    private static void addDashedRing(BufferBuilder b, Matrix4f m, double cx, double cy, double cz,
                                      double radius, int dashes, double fill, double rot, double halfW,
                                      float r, float g, float bl, float alpha, int ringSeg, float detail) {
        if (alpha <= 0.004f || dashes < 1 || radius <= 0) {
            return;
        }
        int drawnDashes = VisualLod.scale(dashes, detail);
        int dashStep = Math.max(1, dashes / drawnDashes);
        int perDash = Math.max(2, ringSeg / dashes);
        double sector = (Math.PI * 2.0) / dashes;
        double arc = sector * fill;

        for (int d = 0; d < dashes; d += dashStep) {
            double start = rot + sector * d;
            for (int s = 0; s < perDash; s++) {
                double a0 = start + arc * s / perDash;
                double a1 = start + arc * (s + 1) / perDash;
                addLine(b, m,
                        cx + Math.cos(a0) * radius, cy, cz + Math.sin(a0) * radius,
                        cx + Math.cos(a1) * radius, cy, cz + Math.sin(a1) * radius,
                        halfW, r, g, bl, alpha, alpha);
            }
        }
    }

    // 星屑位置按下标散列，不是均布，数量可以直接截断
    private static void addStarField(BufferBuilder b, Matrix4f m, double cx, double cy, double cz,
                                     double radius, float now,
                                     float r, float g, float bl, float alpha, float detail) {
        if (alpha <= 0.004f) {
            return;
        }
        final int total = 14;
        int drawn = VisualLod.scale(total, detail);
        for (int i = 0; i < drawn; i++) {
            // 2.39996 是弧度制的黄金角，星星不会排成规则的圈
            double ang = i * 2.39996 + now * 0.004;
            double rr = radius * (0.30 + 0.62 * frac(i * 0.6180339887f));
            double sx = Math.cos(ang) * rr;
            double sz = Math.sin(ang) * rr;
            float tw = 0.5f + 0.5f * Mth.sin(now * 0.20f + i * 2.1f);
            addSpark(b, m, cx + sx, cy, cz + sz,
                    (float) (radius * 0.030) * (0.6f + 0.7f * tw),
                    r, g, bl, alpha * tw);
        }
    }
}
