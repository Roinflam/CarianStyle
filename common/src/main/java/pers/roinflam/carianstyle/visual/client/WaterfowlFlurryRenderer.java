package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.client.RenderLevelStageEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.joml.Matrix4f;
import pers.roinflam.carianstyle.network.CombatArtEffectPacket;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 单独一个渲染器：CombatArtEffectRenderer 跳过不认识的类型，这里在同一阶段只画 TYPE_WATERFOWL_FLURRY，共用 VisualBatch，仍是一次 draw call。
// 包里没有「第几段」，交叉靠服务端每段的 yaw 偏移和这里按 birthMs 派生的扫向、高度；加字段就得改包格式和所有类型的构造点。
// 要调 VisualLod.countInstance()，少登记一个渲染器 crowdFactor 就算不准，别的重量级渲染器削得不够。
// 细节系数按到刀光边缘的距离取，不按中心：半径以后调大了也不会站在刀光里却被当成远处。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class WaterfowlFlurryRenderer {

    private static final double CULL = 64.0;
    private static final double CULL_SQR = CULL * CULL;

    private static final int WATERFOWL_EDGE = 0xFFFFFF;
    private static final int WATERFOWL_STEEL = 0xDCE4EE;
    // 比出血的 0xE0202F、猩红腐败的 0xE0244A 暗一档，又只在最外一圈，免得看成目标在流血
    private static final int WATERFOWL_SCARLET = 0xB01A2E;

    // C_ 开头的是类加载时解包一次、一直复用的颜色数组，只读，别往里写
    private static final float[] C_EDGE = VisualColor.constant(WATERFOWL_EDGE);
    private static final float[] C_STEEL = VisualColor.constant(WATERFOWL_STEEL);
    private static final float[] C_SCARLET = VisualColor.constant(WATERFOWL_SCARLET);

    // 比居合的 150° 窄：跨度宽了每一道都像居合，连起来看不出是多段
    private static final float SWEEP_SPAN_DEG = 110f;
    private static final float SWEEP_SPAN = SWEEP_SPAN_DEG * ((float) Math.PI / 180f);
    // 380ms 里前 114ms 扫完、后 266ms 消散；两段都快看不清，都慢显得黏
    private static final float SWEEP_RATIO = 0.3f;
    private static final int ARC_SEGMENTS = 24;
    // 110° 分 10 段，3.6 格半径下离真弧约 2cm，一闪而过看不出折线
    private static final int ARC_SEGMENTS_MIN = 10;

    private static final float SLASH_HEIGHT_BASE = 0.95f;
    // 相邻几段高度错开不共面：共面的话方位再错开，从侧面看也只是几条平行线
    private static final float SLASH_HEIGHT_STAGGER = 0.45f;

    private WaterfowlFlurryRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 开关要在实体查询和几何计算之前判断，放进循环里只省了绘制，SharedEntityQuery 和遍历照样跑
        if (!VisualToggle.isEnabled(VisualEffectType.WATERFOWL_FLURRY)) {
            return;
        }
        List<CombatArtEffectManager.CombatArtEffect> list = CombatArtEffectManager.getActive();
        if (list.isEmpty()) {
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
        long now = System.currentTimeMillis();

        for (CombatArtEffectManager.CombatArtEffect fx : list) {
            if (fx.type != CombatArtEffectPacket.TYPE_WATERFOWL_FLURRY) {
                continue;
            }

            double dx = fx.x - cam.x;
            double dy = fx.y - cam.y;
            double dz = fx.z - cam.z;
            double distSqr = dx * dx + dy * dy + dz * dz;
            if (distSqr > CULL_SQR) {
                continue;
            }

            float p = CombatArtEffectManager.progressFor(fx, now);
            if (p <= 0.0005f || p >= 1f) {
                continue;
            }

            double edge = Math.max(0.0, Math.sqrt(distSqr) - fx.radius);
            float detail = VisualLod.detail(edge * edge);
            VisualLod.countInstance();

            drawFlurrySlash(builder, matrix,
                    (float) dx, (float) dy, (float) dz,
                    fx.radius, fx.baseAngle, fx.birthMs, p, detail);
        }
    }

    private static void drawFlurrySlash(BufferBuilder b, Matrix4f m,
                                        float cx, float cyFoot, float cz,
                                        float radius, float baseAngle, long birthMs,
                                        float p, float detail) {
        float sweep = easeOutCubic(clamp01(p / SWEEP_RATIO));
        float fade = 1f - smoothstep(SWEEP_RATIO, 1f, p);
        if (fade <= 0f || sweep <= 0f) {
            return;
        }

        long h = hashOf(birthMs);
        boolean reversed = (h & 1L) != 0L;
        float heightOffset = (((h >>> 8) & 0xFFL) / 255f - 0.5f) * SLASH_HEIGHT_STAGGER;
        float slashY = cyFoot + SLASH_HEIGHT_BASE + heightOffset;

        float startAngle = baseAngle + (reversed ? SWEEP_SPAN * 0.5f : -SWEEP_SPAN * 0.5f);
        float span = reversed ? -SWEEP_SPAN : SWEEP_SPAN;

        int segments = VisualLod.scaleSegments(ARC_SEGMENTS, ARC_SEGMENTS_MIN, detail);

        drawSlashArc(b, m, cx, slashY, cz, radius * 1.0f, radius * 1.14f,
                startAngle, span, sweep, segments, C_SCARLET, 0.4f * fade);
        drawSlashArc(b, m, cx, slashY, cz, radius * 0.84f, radius * 1.02f,
                startAngle, span, sweep, segments, C_STEEL, 0.78f * fade);
        drawSlashArc(b, m, cx, slashY, cz, radius * 0.94f, radius * 0.99f,
                startAngle, span, sweep, segments, C_EDGE, 1.0f * fade);

        // 只有 12 个顶点，不走 LOD 削减
        if (sweep < 1f) {
            float frontAngle = startAngle + span * sweep;
            float fx = cx + Mth.cos(frontAngle) * radius;
            float fz = cz + Mth.sin(frontAngle) * radius;
            spark(b, m, fx, fz, slashY, radius * 0.09f + 0.08f, C_EDGE, 0.92f * fade);
        }
    }

    // 同一道特效整段生命周期内要不变，不然刀光逐帧跳；相隔 2 tick（约 100ms）的两道要不同，不然连斩不交叉
    private static long hashOf(long birthMs) {
        long s = birthMs * 0x9E3779B97F4A7C15L;
        s ^= (s >>> 29);
        s *= 0xBF58476D1CE4E5B9L;
        s ^= (s >>> 32);
        return s == 0L ? 0x9E3779B97F4A7C15L : s;
    }

    // 透明度按 u^1.6 而不是线性，尾巴散得快、亮度集中在前端，更像高速挥砍的残影。
    // span 可以为负，弧从另一端反向长出来
    private static void drawSlashArc(BufferBuilder b, Matrix4f m,
                                     float cx, float cy, float cz,
                                     float rInner, float rOuter,
                                     float startAngle, float span, float sweep,
                                     int segments, float[] col, float alpha) {
        if (sweep <= 0f || alpha <= 0.002f || rOuter <= rInner) {
            return;
        }
        int drawn = Math.max(1, Math.round(segments * sweep));
        float segAngle = span * sweep / drawn;
        float r = col[0], g = col[1], bl = col[2];

        for (int i = 0; i < drawn; i++) {
            float a0 = startAngle + segAngle * i;
            float a1 = a0 + segAngle;
            float u0 = (float) i / drawn;
            float u1 = (float) (i + 1) / drawn;
            float alpha0 = alpha * (float) Math.pow(u0, 1.6);
            float alpha1 = alpha * (float) Math.pow(u1, 1.6);

            float cos0 = Mth.cos(a0), sin0 = Mth.sin(a0);
            float cos1 = Mth.cos(a1), sin1 = Mth.sin(a1);

            float ox0 = cx + rOuter * cos0, oz0 = cz + rOuter * sin0;
            float ox1 = cx + rOuter * cos1, oz1 = cz + rOuter * sin1;
            float ix0 = cx + rInner * cos0, iz0 = cz + rInner * sin0;
            float ix1 = cx + rInner * cos1, iz1 = cz + rInner * sin1;

            b.vertex(m, ox0, cy, oz0).color(r, g, bl, alpha0).endVertex();
            b.vertex(m, ox1, cy, oz1).color(r, g, bl, alpha1).endVertex();
            b.vertex(m, ix1, cy, iz1).color(r, g, bl, alpha1).endVertex();

            b.vertex(m, ox0, cy, oz0).color(r, g, bl, alpha0).endVertex();
            b.vertex(m, ix1, cy, iz1).color(r, g, bl, alpha1).endVertex();
            b.vertex(m, ix0, cy, iz0).color(r, g, bl, alpha0).endVertex();
        }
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
