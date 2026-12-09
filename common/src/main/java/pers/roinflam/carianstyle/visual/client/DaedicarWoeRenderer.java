package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.client.RenderLevelStageEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import org.joml.Matrix4f;
import pers.roinflam.carianstyle.utils.Reference;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import javax.annotation.Nullable;
import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 不发包：附魔在装备的 NBT 里，随装备槽同步给所有观察者，客户端直接读，和 CalamityRenderer、DarkMoonRenderer 一样。
// 只扫 4 件护甲槽；这个附魔要是能上别的槽，把 getArmorSlots() 换成遍历 EquipmentSlot.values()。
// 人偶画在相机 right / up 张成的平面里，始终正对观察者，侧着看人形会退化成几根竖线。
// 要调 countInstance()，少登记一个别的渲染器就削得不够；骨架不削，少一条线就读不出人形。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class DaedicarWoeRenderer {

    private static final String WOE_ID = "daedicar_woe";

    // 不能大于 SharedEntityQuery.QUERY_RANGE，否则会漏实体
    private static final double CULL = 48.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);
    // 防 z-fighting
    private static final float Y_OFFSET = 0.02f;

    // 动画时间要先减掉它再转 float：currentTimeMillis()/1000f 约 1.7e9，超出 float 精度，逐帧算出来都一样，动画就停了
    private static final long START_MILLIS = System.currentTimeMillis();

    private static final int WOE_PALE = 0xE8E0CE;
    private static final int WOE_THREAD = 0x8E74B4;
    private static final int WOE_DEEP = 0x2E2242;

    // C_ 开头的是类加载时解包一次、一直复用的颜色数组，只读：传给 VisualColor.*Into 当 dst 会把这个配色永久改掉
    private static final float[] C_PALE = VisualColor.constant(WOE_PALE);
    private static final float[] C_THREAD = VisualColor.constant(WOE_THREAD);
    private static final float[] C_DEEP = VisualColor.constant(WOE_DEEP);

    private static final float DOLL_HEIGHT_FACTOR = 1.5f;
    private static final float DOLL_SIZE_FACTOR = 0.52f;
    private static final float DOLL_LIMB_HALF = 0.022f;
    private static final int DOLL_HEAD_SEGMENTS = 12;
    // 6 段还是个圆头，再少就读成方块了
    private static final int DOLL_HEAD_SEGMENTS_MIN = 6;
    private static final float DOLL_ALPHA = 0.88f;

    private static final float SWING_SPEED = 0.9f;
    private static final float SWING_AMOUNT = 0.17f;
    private static final float TWITCH_PERIOD = 3.1f;
    private static final float TWITCH_WINDOW = 0.09f;
    private static final float TWITCH_SHAKE_SPEED = 38f;
    private static final float TWITCH_AMOUNT = 0.22f;

    private static final float HANG_LINE_LENGTH = 1.1f;
    private static final float THREAD_HALF = 0.012f;
    private static final float THREAD_KEEP_THRESHOLD = 0.45f;

    private static final int RING_SEGMENTS = 20;
    private static final int RING_SEGMENTS_MIN = 8;
    private static final float RING_RADIUS_FACTOR = 1.0f;
    private static final float RING_HALF_WIDTH = 0.035f;
    private static final float RING_ALPHA = 0.38f;
    private static final float RING_BREATH_SPEED = 0.7f;

    private static Enchantment woeCache;
    private static boolean woeResolved;

    private DaedicarWoeRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 放在实体查询和几何计算之前，放进循环里就只省了绘制，SharedEntityQuery 和遍历照付
        if (!VisualToggle.isEnabled(VisualEffectType.DAEDICAR_WOE)) {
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
        Enchantment woe = resolveWoe();
        if (woe == null) {
            // 附魔被 uninstallEnchantment 配置禁掉时没注册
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

        Matrix4f matrix = VisualBatch.matrix();
        float rgX = VisualBatch.rightX();
        float rgY = VisualBatch.rightY();
        float rgZ = VisualBatch.rightZ();
        float upX = VisualBatch.upX();
        float upY = VisualBatch.upY();
        float upZ = VisualBatch.upZ();

        float partial = VisualBatch.partialTick();
        float time = (System.currentTimeMillis() - START_MILLIS) / 1000f;

        for (LivingEntity entity : candidates) {
            if (!hasWoe(entity, woe)) {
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

            drawCursedRing(builder, matrix, rx, ryFoot + Y_OFFSET, rz, width,
                    time, entity.getId(), detail);
            drawDoll(builder, matrix, rx, ryFoot, rz, width, height,
                    time, entity.getId(), rgX, rgY, rgZ, upX, upY, upZ, detail);
        }
    }

    // isEnchanted() 只看 NBT 标签在不在、不反序列化，先拿它把裸装和没附魔的筛掉
    private static boolean hasWoe(LivingEntity entity, Enchantment woe) {
        for (ItemStack armor : entity.getArmorSlots()) {
            if (armor.isEmpty() || !armor.isEnchanted()) {
                continue;
            }
            if (EnchantmentHelper.getItemEnchantmentLevel(woe, armor) > 0) {
                return true;
            }
        }
        return false;
    }

    // 注册表在模组加载完才能用；解析成功才记完成，没成功下次再试，免得注册表还没好时把 null 定死
    @Nullable
    private static Enchantment resolveWoe() {
        if (!woeResolved) {
            woeCache = BuiltInRegistries.ENCHANTMENT.get(
                    new ResourceLocation(Reference.MOD_ID, WOE_ID));
            woeResolved = (woeCache != null);
        }
        return woeCache;
    }

    private static void drawDoll(BufferBuilder b, Matrix4f m,
                                 float cx, float cyFoot, float cz,
                                 float width, float height,
                                 float time, int seedId,
                                 float rgX, float rgY, float rgZ,
                                 float upX, float upY, float upZ, float detail) {
        float size = width * DOLL_SIZE_FACTOR;
        if (size <= 0.02f) {
            return;
        }
        float ox = cx;
        float oy = cyFoot + height * DOLL_HEIGHT_FACTOR;
        float oz = cz;

        float swing = Mth.sin(time * SWING_SPEED + seedId * 0.7f) * SWING_AMOUNT;

        float twitchCycle = frac(time / TWITCH_PERIOD + seedId * 0.21f);
        float twitch = 0f;
        if (twitchCycle < TWITCH_WINDOW) {
            float k = 1f - twitchCycle / TWITCH_WINDOW;
            twitch = Mth.sin(time * TWITCH_SHAKE_SPEED) * TWITCH_AMOUNT * k * k;
        }
        float angle = swing + twitch;
        float cosA = Mth.cos(angle);
        float sinA = Mth.sin(angle);

        final float pivotV = 1.05f;
        float alpha = DOLL_ALPHA;

        final float headU = 0f, headV = 0.72f;
        final float neckU = 0f, neckV = 0.46f;
        final float hipU = 0f, hipV = -0.16f;
        final float shoulderU = 0f, shoulderV = 0.30f;
        final float armLU = -0.42f, armLV = 0.02f;
        final float armRU = 0.48f, armRV = -0.16f;
        final float legLU = -0.26f, legLV = -0.78f;
        final float legRU = 0.24f, legRV = -0.80f;

        limb(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ, size, cosA, sinA, pivotV,
                neckU, neckV, hipU, hipV, C_PALE, alpha);
        limb(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ, size, cosA, sinA, pivotV,
                shoulderU, shoulderV, armLU, armLV, C_PALE, alpha);
        limb(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ, size, cosA, sinA, pivotV,
                shoulderU, shoulderV, armRU, armRV, C_PALE, alpha * 0.85f);
        limb(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ, size, cosA, sinA, pivotV,
                hipU, hipV, legLU, legLV, C_PALE, alpha);
        limb(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ, size, cosA, sinA, pivotV,
                hipU, hipV, legRU, legRV, C_PALE, alpha);

        limb(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ, size, cosA, sinA, pivotV,
                -0.14f, 0.28f, 0.14f, 0.14f, C_DEEP, alpha * 0.9f);
        limb(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ, size, cosA, sinA, pivotV,
                -0.14f, 0.14f, 0.14f, 0.28f, C_DEEP, alpha * 0.9f);

        int headSegments = VisualLod.scaleSegments(
                DOLL_HEAD_SEGMENTS, DOLL_HEAD_SEGMENTS_MIN, detail);
        float hu = rotU(headU, headV, cosA, sinA, pivotV);
        float hv = rotV(headU, headV, cosA, sinA, pivotV);
        planeDisc(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ,
                hu * size, hv * size, size * 0.22f, headSegments,
                C_PALE, alpha, alpha * 0.35f);

        if (VisualLod.keepLayer(detail, THREAD_KEEP_THRESHOLD)) {
            // 吊点不随摇晃动，直接用局部坐标
            planeLine(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ,
                    0f, pivotV * size, 0f, (pivotV + HANG_LINE_LENGTH) * size,
                    THREAD_HALF, C_THREAD, alpha * 0.8f, 0f);

            float headTopY = cyFoot + height * 1.02f;
            float lu = rotU(legLU, legLV, cosA, sinA, pivotV) * size;
            float lv = rotV(legLU, legLV, cosA, sinA, pivotV) * size;
            float ru = rotU(legRU, legRV, cosA, sinA, pivotV) * size;
            float rv = rotV(legRU, legRV, cosA, sinA, pivotV) * size;
            float lx = ox + rgX * lu + upX * lv;
            float ly = oy + rgY * lu + upY * lv;
            float lz = oz + rgZ * lu + upZ * lv;
            float rx2 = ox + rgX * ru + upX * rv;
            float ry2 = oy + rgY * ru + upY * rv;
            float rz2 = oz + rgZ * ru + upZ * rv;
            worldLine(b, m, lx, ly, lz, cx - width * 0.18f, headTopY, cz,
                    THREAD_HALF, C_THREAD, alpha * 0.55f, 0f);
            worldLine(b, m, rx2, ry2, rz2, cx + width * 0.18f, headTopY, cz,
                    THREAD_HALF, C_THREAD, alpha * 0.55f, 0f);
        }
    }

    private static void limb(BufferBuilder b, Matrix4f m,
                             float ox, float oy, float oz,
                             float rgX, float rgY, float rgZ,
                             float upX, float upY, float upZ,
                             float size, float cosA, float sinA, float pivotV,
                             float u1, float v1, float u2, float v2,
                             float[] col, float alpha) {
        float a1u = rotU(u1, v1, cosA, sinA, pivotV) * size;
        float a1v = rotV(u1, v1, cosA, sinA, pivotV) * size;
        float a2u = rotU(u2, v2, cosA, sinA, pivotV) * size;
        float a2v = rotV(u2, v2, cosA, sinA, pivotV) * size;
        planeLine(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ,
                a1u, a1v, a2u, a2v, DOLL_LIMB_HALF, col, alpha, alpha);
    }

    private static float rotU(float u, float v, float cosA, float sinA, float pivotV) {
        float dv = v - pivotV;
        return u * cosA - dv * sinA;
    }

    private static float rotV(float u, float v, float cosA, float sinA, float pivotV) {
        float dv = v - pivotV;
        return pivotV + u * sinA + dv * cosA;
    }

    private static void drawCursedRing(BufferBuilder b, Matrix4f m,
                                       float cx, float cy, float cz, float width,
                                       float time, int seedId, float detail) {
        float breath = 0.9f + 0.1f * Mth.sin(time * RING_BREATH_SPEED + seedId * 0.4f);
        float radius = width * RING_RADIUS_FACTOR * breath;
        int segments = VisualLod.scaleSegments(RING_SEGMENTS, RING_SEGMENTS_MIN, detail);
        ring(b, m, cx, cy, cz, radius, segments, RING_HALF_WIDTH,
                C_PALE, RING_ALPHA * breath);
    }

    private static void planeLine(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float rgX, float rgY, float rgZ,
                                  float upX, float upY, float upZ,
                                  float u1, float v1, float u2, float v2,
                                  float hw, float[] col, float a1, float a2) {
        if (a1 <= 0.004f && a2 <= 0.004f) {
            return;
        }
        float du = u2 - u1;
        float dv = v2 - v1;
        float len = Mth.sqrt(du * du + dv * dv);
        if (len < 1.0e-6f) {
            return;
        }
        float nu = -dv / len * hw;
        float nv = du / len * hw;

        float r = col[0], g = col[1], bl = col[2];

        float au1 = u1 + nu, av1 = v1 + nv;
        float au2 = u1 - nu, av2 = v1 - nv;
        float bu1 = u2 + nu, bv1 = v2 + nv;
        float bu2 = u2 - nu, bv2 = v2 - nv;

        float ax1 = cx + rgX * au1 + upX * av1;
        float ay1 = cy + rgY * au1 + upY * av1;
        float az1 = cz + rgZ * au1 + upZ * av1;
        float ax2 = cx + rgX * au2 + upX * av2;
        float ay2 = cy + rgY * au2 + upY * av2;
        float az2 = cz + rgZ * au2 + upZ * av2;
        float bx1 = cx + rgX * bu1 + upX * bv1;
        float by1 = cy + rgY * bu1 + upY * bv1;
        float bz1 = cz + rgZ * bu1 + upZ * bv1;
        float bx2 = cx + rgX * bu2 + upX * bv2;
        float by2 = cy + rgY * bu2 + upY * bv2;
        float bz2 = cz + rgZ * bu2 + upZ * bv2;

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx1, by1, bz1).color(r, g, bl, a2).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();
        b.vertex(m, ax2, ay2, az2).color(r, g, bl, a1).endVertex();
    }

    private static void planeDisc(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float rgX, float rgY, float rgZ,
                                  float upX, float upY, float upZ,
                                  float cu, float cv, float radius, int segments,
                                  float[] col, float centerAlpha, float edgeAlpha) {
        if (radius <= 1.0e-4f || (centerAlpha <= 0.004f && edgeAlpha <= 0.004f)) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float ox = cx + rgX * cu + upX * cv;
        float oy = cy + rgY * cu + upY * cv;
        float oz = cz + rgZ * cu + upZ * cv;

        float pex = 0f, pey = 0f, pez = 0f;
        for (int i = 0; i <= segments; i++) {
            float ang = TAU * i / segments;
            float eu = Mth.cos(ang) * radius;
            float ev = Mth.sin(ang) * radius;
            float ex = ox + rgX * eu + upX * ev;
            float ey = oy + rgY * eu + upY * ev;
            float ez = oz + rgZ * eu + upZ * ev;
            if (i > 0) {
                b.vertex(m, ox, oy, oz).color(r, g, bl, centerAlpha).endVertex();
                b.vertex(m, pex, pey, pez).color(r, g, bl, edgeAlpha).endVertex();
                b.vertex(m, ex, ey, ez).color(r, g, bl, edgeAlpha).endVertex();
            }
            pex = ex;
            pey = ey;
            pez = ez;
        }
    }

    // 牵连线两端都在世界空间里，不在同一个 billboard 平面上，只能用这个，不能用 planeLine
    private static void worldLine(BufferBuilder b, Matrix4f m,
                                  float x1, float y1, float z1,
                                  float x2, float y2, float z2,
                                  float hw, float[] col, float a1, float a2) {
        if (a1 <= 0.004f && a2 <= 0.004f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        worldQuad(b, m, x1 - hw, y1, z1, x1 + hw, y1, z1,
                x2 + hw, y2, z2, x2 - hw, y2, z2, r, g, bl, a1, a2);
        worldQuad(b, m, x1, y1, z1 - hw, x1, y1, z1 + hw,
                x2, y2, z2 + hw, x2, y2, z2 - hw, r, g, bl, a1, a2);
    }

    private static void worldQuad(BufferBuilder b, Matrix4f m,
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

    private static float frac(float x) {
        return x - (float) Math.floor(x);
    }
}
