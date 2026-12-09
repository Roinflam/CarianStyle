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

// 主色是癫火黄：灾祸是癫火系的诅咒，不是流血；充血红只留在眼眶血丝上。
// 眼睛放在宿主自己胸口、做成竖瞳，身上整个烧癫火，和嘶吼那只飘在敌人头顶的充血之眼分开。
// 不用网络包：附魔在护甲 NBT 里，随装备槽同步给所有观察者，客户端直接读得到。
// 丝线和火舌角度均布，LOD 按步长抽，截断的话火只朝一边烧。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class CalamityRenderer {

    private static final String CALAMITY_ID = "calamity";

    // 不能大于 SharedEntityQuery.QUERY_RANGE，不然会漏实体
    private static final double CULL = 48.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);
    private static final float Y_OFFSET = 0.02f;

    // 用差值再转 float：currentTimeMillis()/1000f 约 1.7e9，超出 float 精度，逐帧算出来一样，动画不动
    private static final long START_MILLIS = System.currentTimeMillis();

    private static final int FRENZY_CORE = 0xFFF6C8;
    private static final int FRENZY_YELLOW = 0xFFD21E;
    private static final int FRENZY_CHAR = 0x2A1608;
    private static final int CALAMITY_BLOOD = 0x9E1A18;

    // C_ 开头的是类加载时解包好的常量，只读：Java 数组没法设成不可变，
    // 误当 VisualColor.*Into 的 dst 传进去，这个配色以后每帧都是错的
    private static final float[] C_CORE = VisualColor.constant(FRENZY_CORE);
    private static final float[] C_YELLOW = VisualColor.constant(FRENZY_YELLOW);
    private static final float[] C_CHAR = VisualColor.constant(FRENZY_CHAR);
    private static final float[] C_BLOOD = VisualColor.constant(CALAMITY_BLOOD);

    private static final float EYE_HEIGHT_FACTOR = 0.68f;
    private static final float EYE_SIZE_FACTOR = 0.62f;
    private static final float EYE_HALF_WIDTH = 0.5f;
    private static final float EYE_HALF_HEIGHT = 0.26f;
    private static final int EYE_ARC_SEGMENTS = 12;
    // 6 段还看得出是弧，再低就成折线了
    private static final int EYE_ARC_SEGMENTS_MIN = 6;
    private static final float EYE_RIM_HALF = 0.018f;
    private static final float EYE_RIM_FLICKER = 0.035f;
    private static final float EYE_RIM_FLICKER_SPEED = 9.5f;
    private static final float EYE_ALPHA = 0.95f;

    private static final float PUPIL_HALF_WIDTH = 0.045f;
    private static final float PUPIL_HEIGHT_RATIO = 0.86f;
    // 两个不成整数比的频率叠加，脉动没有固定周期；单一正弦看着像规律的呼吸，不够不安
    private static final float PUPIL_PULSE_A = 1.7f;
    private static final float PUPIL_PULSE_B = 4.3f;

    private static final int VEIN_COUNT = 4;
    private static final float VEIN_HALF = 0.009f;
    private static final float VEIN_ALPHA = 0.7f;
    private static final float VEIN_KEEP_THRESHOLD = 0.55f;

    private static final int EYE_FLAME_COUNT = 3;
    private static final float EYE_FLAME_HEIGHT = 0.75f;
    private static final float EYE_FLAME_WIDTH = 0.2f;
    private static final float EYE_FLAME_KEEP_THRESHOLD = 0.35f;

    private static final int THREAD_COUNT = 8;
    private static final int THREAD_SEGMENTS = 3;
    // 2 段还是一条带折角的线，1 段就成直棍了
    private static final int THREAD_SEGMENTS_MIN = 2;
    private static final float THREAD_ORIGIN_FACTOR = 0.3f;
    private static final float THREAD_LENGTH_FACTOR = 1.85f;
    private static final float THREAD_SAG = 0.32f;
    private static final float THREAD_HALF_WIDTH = 0.024f;
    private static final float THREAD_ORBIT_SPEED = 0.14f;
    private static final float THREAD_WAVE_SPEED = 1.35f;
    private static final float THREAD_WAVE_AMOUNT = 0.16f;
    private static final float THREAD_BURN_SPEED = 11f;
    private static final float THREAD_BASE_ALPHA = 0.82f;
    private static final float THREAD_TIP_FLAME = 0.34f;
    private static final float THREAD_TIP_KEEP_THRESHOLD = 0.5f;

    private static final float TUG_PERIOD = 2.4f;
    private static final float TUG_WINDOW = 0.22f;
    private static final float TUG_SHORTEN = 0.28f;

    private static final int BODY_FLAME_COUNT = 6;
    private static final float BODY_FLAME_RADIUS = 0.5f;
    private static final float BODY_FLAME_HEIGHT = 0.62f;
    private static final float BODY_FLAME_WIDTH = 0.34f;
    private static final float BODY_FLAME_KEEP_THRESHOLD = 0.42f;

    private static final int FLAME_SEGMENTS = 6;
    // 3 段还是一撮尖头的火，再低就成三角形了
    private static final int FLAME_SEGMENTS_MIN = 3;
    private static final float FLAME_SWAY_SPEED = 5.2f;
    private static final float FLAME_SWAY_AMOUNT = 0.55f;

    private static final int CHAR_SEGMENTS = 20;
    private static final int CHAR_SEGMENTS_MIN = 8;
    private static final float CHAR_RADIUS_FACTOR = 1.15f;
    private static final float CHAR_ALPHA = 0.42f;
    private static final int EMBER_COUNT = 6;
    private static final float EMBER_SIZE = 0.04f;
    private static final float EMBER_KEEP_THRESHOLD = 0.5f;

    // 注册表要等模组加载完才能查，所以懒解析，解析成功后就不变了
    private static Enchantment calamityCache;
    private static boolean calamityResolved;

    private CalamityRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 开关要判断在实体查询和几何计算之前，放进循环里就只省掉了绘制
        if (!VisualToggle.isEnabled(VisualEffectType.CALAMITY)) {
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
        Enchantment calamity = resolveCalamity();
        if (calamity == null) {
            // 附魔可能被 uninstallEnchantment 配置禁用了，没注册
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
        float partial = VisualBatch.partialTick();
        float time = (System.currentTimeMillis() - START_MILLIS) / 1000f;

        for (LivingEntity entity : candidates) {
            if (!hasCalamity(entity, calamity)) {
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
            // 少一个渲染器登记，全局 crowdFactor 就算不准
            VisualLod.countInstance();

            float width = entity.getBbWidth();
            float height = entity.getBbHeight();

            float rx = (float) dx;
            float ryFoot = (float) dy;
            float rz = (float) dz;
            int seedId = entity.getId();

            drawCharPool(builder, matrix, rx, ryFoot + Y_OFFSET, rz, width,
                    time, seedId, detail);
            drawBodyFlames(builder, matrix, rx, ryFoot, rz, width, height,
                    time, seedId, detail);
            drawThreads(builder, matrix, rx, ryFoot, rz, width, height,
                    time, seedId, detail);
            drawFrenzyEye(builder, matrix, rx, ryFoot, rz, width, height,
                    time, seedId, detail);
        }
    }

    // 只扫护甲槽；灾祸要是不只是护甲附魔，把 getArmorSlots() 换成遍历 EquipmentSlot.values()
    private static boolean hasCalamity(LivingEntity entity, Enchantment calamity) {
        for (ItemStack armor : entity.getArmorSlots()) {
            if (armor.isEmpty() || !armor.isEnchanted()) {
                continue;
            }
            if (EnchantmentHelper.getItemEnchantmentLevel(calamity, armor) > 0) {
                return true;
            }
        }
        return false;
    }

    // 解析到了才标记完成，注册表还没就绪时不能把 null 固化下来
    @Nullable
    private static Enchantment resolveCalamity() {
        if (!calamityResolved) {
            calamityCache = BuiltInRegistries.ENCHANTMENT.get(
                    new ResourceLocation(Reference.MOD_ID, CALAMITY_ID));
            calamityResolved = (calamityCache != null);
        }
        return calamityCache;
    }

    // 整只眼在 billboard 平面里正对相机，眼睛侧着看就垮了。
    // 眼眶填充、轮廓、竖瞳不削，只缩弧线分段，辨识度全在这里；血丝和眼上火苗可以整层跳过。
    private static void drawFrenzyEye(BufferBuilder b, Matrix4f m,
                                      float cx, float cyFoot, float cz,
                                      float width, float height,
                                      float time, int seedId, float detail) {
        float size = width * EYE_SIZE_FACTOR;
        if (size <= 0.02f) {
            return;
        }
        float ox = cx;
        float oy = cyFoot + height * EYE_HEIGHT_FACTOR;
        float oz = cz;

        float rgX = VisualBatch.rightX();
        float rgY = VisualBatch.rightY();
        float rgZ = VisualBatch.rightZ();
        float upX = VisualBatch.upX();
        float upY = VisualBatch.upY();
        float upZ = VisualBatch.upZ();

        float a = size * EYE_HALF_WIDTH;
        float h = size * EYE_HALF_HEIGHT;
        int segments = VisualLod.scaleSegments(
                EYE_ARC_SEGMENTS, EYE_ARC_SEGMENTS_MIN, detail);
        float phase = seedId * 0.37f;

        for (int i = 0; i < segments; i++) {
            float u0 = -a + 2f * a * i / segments;
            float u1 = -a + 2f * a * (i + 1) / segments;
            float v0 = lensV(u0, a, h);
            float v1 = lensV(u1, a, h);
            planeQuad(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ,
                    u0, v0, u1, v1, u1, -v1, u0, -v0,
                    C_CHAR, EYE_ALPHA * 0.92f);
        }

        float prevUpV = 0f;
        float prevLoV = 0f;
        float prevU = -a;
        for (int i = 1; i <= segments; i++) {
            float u = -a + 2f * a * i / segments;
            float t = (float) i / segments;
            float jitter = Mth.sin(time * EYE_RIM_FLICKER_SPEED + phase + t * 7.3f)
                    * size * EYE_RIM_FLICKER;
            float upV = lensV(u, a, h) + jitter;
            float loV = -lensV(u, a, h) - jitter * 0.8f;

            planeLine(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ,
                    prevU, prevUpV, u, upV, EYE_RIM_HALF, C_YELLOW,
                    EYE_ALPHA, EYE_ALPHA);
            planeLine(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ,
                    prevU, prevLoV, u, loV, EYE_RIM_HALF, C_YELLOW,
                    EYE_ALPHA, EYE_ALPHA);

            prevU = u;
            prevUpV = upV;
            prevLoV = loV;
        }

        // 用暗红不用亮红，亮红会跟癫火黄打架
        if (VisualLod.keepLayer(detail, VEIN_KEEP_THRESHOLD)) {
            for (int i = 0; i < VEIN_COUNT; i++) {
                boolean left = (i & 1) == 0;
                float side = left ? -1f : 1f;
                float k = (i < 2) ? 0.55f : 0.35f;
                float startU = side * a * 0.92f;
                float endU = side * a * (0.92f - k);
                float vOff = ((i & 2) == 0) ? h * 0.3f : -h * 0.3f;
                planeLine(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ,
                        startU, 0f, endU, vOff, VEIN_HALF, C_BLOOD,
                        VEIN_ALPHA, 0f);
            }
        }

        float dilate = 0.55f + 0.45f * (
                0.5f + 0.5f * Mth.sin(time * PUPIL_PULSE_A + phase))
                * (0.6f + 0.4f * Mth.sin(time * PUPIL_PULSE_B + phase * 2.1f));
        float pw = size * PUPIL_HALF_WIDTH * dilate;
        float ph = h * PUPIL_HEIGHT_RATIO;
        planeLine(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ,
                0f, -ph, 0f, ph, pw, C_YELLOW, EYE_ALPHA, EYE_ALPHA);
        planeLine(b, m, ox, oy, oz, rgX, rgY, rgZ, upX, upY, upZ,
                0f, -ph * 0.7f, 0f, ph * 0.7f, pw * 0.42f, C_CORE,
                EYE_ALPHA, EYE_ALPHA);

        if (VisualLod.keepLayer(detail, EYE_FLAME_KEEP_THRESHOLD)) {
            int flameSegments = VisualLod.scaleSegments(
                    FLAME_SEGMENTS, FLAME_SEGMENTS_MIN, detail);
            for (int i = 0; i < EYE_FLAME_COUNT; i++) {
                float fu = -a * 0.55f + a * 1.1f * i / (EYE_FLAME_COUNT - 1f);
                float fv = lensV(fu, a, h);
                float fx = ox + rgX * fu + upX * fv;
                float fy = oy + rgY * fu + upY * fv;
                float fz = oz + rgZ * fu + upZ * fv;
                float mul = (i == 1) ? 1f : 0.72f;
                drawFlame(b, m, fx, fy, fz,
                        size * EYE_FLAME_HEIGHT * mul, size * EYE_FLAME_WIDTH,
                        time, phase + i * 2.3f, flameSegments, 0.9f);
            }
        }
    }

    private static float lensV(float u, float a, float h) {
        float k = u / a;
        float v = h * (1f - k * k);
        return Math.max(0f, v);
    }

    private static void drawThreads(BufferBuilder b, Matrix4f m,
                                    float cx, float cyFoot, float cz,
                                    float width, float height,
                                    float time, int seedId, float detail) {
        float originY = cyFoot + height * EYE_HEIGHT_FACTOR;
        float originRadius = width * THREAD_ORIGIN_FACTOR;
        float baseLength = width * THREAD_LENGTH_FACTOR;
        float orbit = time * THREAD_ORBIT_SPEED + seedId * 0.5f;

        float tugCycle = frac(time / TUG_PERIOD + seedId * 0.13f);
        float tug = (tugCycle < TUG_WINDOW)
                ? easeOutCubic(1f - tugCycle / TUG_WINDOW) : 0f;

        int drawn = VisualLod.scale(THREAD_COUNT, detail);
        int step = Math.max(1, THREAD_COUNT / drawn);
        int segments = VisualLod.scaleSegments(THREAD_SEGMENTS, THREAD_SEGMENTS_MIN, detail);
        boolean drawTip = VisualLod.keepLayer(detail, THREAD_TIP_KEEP_THRESHOLD);
        int flameSegments = VisualLod.scaleSegments(4, FLAME_SEGMENTS_MIN, detail);

        for (int i = 0; i < THREAD_COUNT; i += step) {
            // 种子和角度都用原始下标 i，抽掉一部分以后留下的丝和全细节时位置一样
            long s = seedFor(seedId, i + 100);
            float lenRand = 0.7f + 0.6f * rngFloat(s);
            s = rngNext(s);
            float angJitter = (rngFloat(s) - 0.5f) * 0.3f;
            s = rngNext(s);
            float wavePhase = rngFloat(s) * TAU;

            float ang = orbit + TAU * i / THREAD_COUNT + angJitter;
            float ca = Mth.cos(ang);
            float sa = Mth.sin(ang);

            float len = baseLength * lenRand * (1f - TUG_SHORTEN * tug);
            float alpha = THREAD_BASE_ALPHA * (0.75f + 0.45f * tug);

            float px = cx + ca * originRadius;
            float py = originY;
            float pz = cz + sa * originRadius;

            for (int seg = 1; seg <= segments; seg++) {
                float u = (float) seg / segments;
                float r = originRadius + (len - originRadius) * u;
                float wave = Mth.sin(time * THREAD_WAVE_SPEED + wavePhase + seg * 1.3f)
                        * width * THREAD_WAVE_AMOUNT * u * (1f - 0.7f * tug);
                float qx = cx + ca * r - sa * wave;
                float qz = cz + sa * r + ca * wave;
                float qy = originY - len * THREAD_SAG * u * u;

                float burn = 0.7f + 0.5f
                        * Mth.sin(time * THREAD_BURN_SPEED + wavePhase + seg * 2.7f);
                float hw = THREAD_HALF_WIDTH * (1f - 0.5f * u) * burn;
                float aPrev = alpha * (1f - 0.45f * (u - 1f / segments));
                float aCur = alpha * (1f - 0.45f * u);
                float[] col = (u < 0.6f) ? C_YELLOW : C_CHAR;

                worldLine(b, m, px, py, pz, qx, qy, qz, hw, col, aPrev, aCur);

                px = qx;
                py = qy;
                pz = qz;
            }

            if (drawTip) {
                float flare = 0.8f + 0.4f * tug;
                drawFlame(b, m, px, py, pz,
                        width * THREAD_TIP_FLAME * flare, width * THREAD_TIP_FLAME * 0.42f,
                        time, wavePhase, flameSegments, alpha);
            }
        }
    }

    private static void drawBodyFlames(BufferBuilder b, Matrix4f m,
                                       float cx, float cyFoot, float cz,
                                       float width, float height,
                                       float time, int seedId, float detail) {
        if (!VisualLod.keepLayer(detail, BODY_FLAME_KEEP_THRESHOLD)) {
            return;
        }
        int drawn = VisualLod.scale(BODY_FLAME_COUNT, detail);
        int step = Math.max(1, BODY_FLAME_COUNT / drawn);
        int flameSegments = VisualLod.scaleSegments(
                FLAME_SEGMENTS, FLAME_SEGMENTS_MIN, detail);
        float radius = width * BODY_FLAME_RADIUS;

        for (int i = 0; i < BODY_FLAME_COUNT; i += step) {
            // 角度按原始 BODY_FLAME_COUNT 算，抽掉一部分以后留下的火舌方位不变
            float ang = TAU * i / BODY_FLAME_COUNT + seedId * 0.31f;
            float fx = cx + Mth.cos(ang) * radius;
            float fz = cz + Mth.sin(ang) * radius;
            float bob = 0.75f + 0.35f * Mth.sin(time * 2.6f + i * 1.9f + seedId * 0.4f);
            drawFlame(b, m, fx, cyFoot + Y_OFFSET, fz,
                    height * BODY_FLAME_HEIGHT * bob, width * BODY_FLAME_WIDTH,
                    time, i * 1.7f + seedId * 0.6f, flameSegments, 0.8f);
        }
    }

    private static void drawCharPool(BufferBuilder b, Matrix4f m,
                                     float cx, float cy, float cz, float width,
                                     float time, int seedId, float detail) {
        float breath = 0.9f + 0.1f * Mth.sin(time * 0.8f + seedId * 0.45f);
        float radius = width * CHAR_RADIUS_FACTOR * breath;
        int segments = VisualLod.scaleSegments(CHAR_SEGMENTS, CHAR_SEGMENTS_MIN, detail);
        drawDisc(b, m, cx, cy, cz, radius, segments,
                C_CHAR[0], C_CHAR[1], C_CHAR[2], CHAR_ALPHA * breath);

        if (VisualLod.keepLayer(detail, EMBER_KEEP_THRESHOLD)) {
            for (int i = 0; i < EMBER_COUNT; i++) {
                float ang = TAU * i / EMBER_COUNT + time * 0.12f + seedId * 0.7f;
                float twinkle = 0.5f + 0.5f * Mth.sin(time * 4.1f + i * 2.3f + seedId);
                if (twinkle <= 0.08f) {
                    continue;
                }
                float ex = cx + Mth.cos(ang) * radius * 0.88f;
                float ez = cz + Mth.sin(ang) * radius * 0.88f;
                billboardDiamond(b, m, ex, cy + 0.02f, ez,
                        EMBER_SIZE * (0.6f + 0.7f * twinkle), C_YELLOW, 0.85f * twinkle);
            }
        }
    }

    private static void drawFlame(BufferBuilder b, Matrix4f m,
                                  float bx, float by, float bz,
                                  float flHeight, float flWidth,
                                  float time, float phase, int segments, float alpha) {
        if (alpha <= 0.01f || flHeight <= 1.0e-3f || flWidth <= 1.0e-3f) {
            return;
        }
        float rgX = VisualBatch.rightX();
        float rgY = VisualBatch.rightY();
        float rgZ = VisualBatch.rightZ();
        float upX = VisualBatch.upX();
        float upY = VisualBatch.upY();
        float upZ = VisualBatch.upZ();

        flameLayer(b, m, bx, by, bz, rgX, rgY, rgZ, upX, upY, upZ,
                flHeight, flWidth, time, phase, segments, C_YELLOW, alpha);
        flameLayer(b, m, bx, by, bz, rgX, rgY, rgZ, upX, upY, upZ,
                flHeight * 0.62f, flWidth * 0.45f, time, phase, segments, C_CORE, alpha * 0.9f);
    }

    private static void flameLayer(BufferBuilder b, Matrix4f m,
                                   float bx, float by, float bz,
                                   float rgX, float rgY, float rgZ,
                                   float upX, float upY, float upZ,
                                   float flHeight, float flWidth,
                                   float time, float phase, int segments,
                                   float[] col, float alpha) {
        float prevU = 0f;
        float prevHalf = flWidth * 0.5f;
        float prevV = 0f;
        for (int i = 1; i <= segments; i++) {
            float t = (float) i / segments;
            float sway = Mth.sin(time * FLAME_SWAY_SPEED + phase + t * 3.6f)
                    * flWidth * FLAME_SWAY_AMOUNT * t;
            float v = flHeight * t;
            float half = flWidth * 0.5f * (1f - t) * (1f - t * 0.35f);
            float aPrev = alpha * (1f - (float) (i - 1) / segments);
            float aCur = alpha * (1f - t);

            planeQuad(b, m, bx, by, bz, rgX, rgY, rgZ, upX, upY, upZ,
                    prevU - prevHalf, prevV, prevU + prevHalf, prevV,
                    sway + half, v, sway - half, v,
                    col, aPrev, aCur);

            prevU = sway;
            prevV = v;
            prevHalf = half;
        }
    }

    // billboard 平面坐标：P = center + right·u + up·v

    private static void planeQuad(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float rgX, float rgY, float rgZ,
                                  float upX, float upY, float upZ,
                                  float u1, float v1, float u2, float v2,
                                  float u3, float v3, float u4, float v4,
                                  float[] col, float alpha) {
        planeQuad(b, m, cx, cy, cz, rgX, rgY, rgZ, upX, upY, upZ,
                u1, v1, u2, v2, u3, v3, u4, v4, col, alpha, alpha);
    }

    private static void planeQuad(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float rgX, float rgY, float rgZ,
                                  float upX, float upY, float upZ,
                                  float u1, float v1, float u2, float v2,
                                  float u3, float v3, float u4, float v4,
                                  float[] col, float alphaA, float alphaB) {
        if (alphaA <= 0.004f && alphaB <= 0.004f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];

        float x1 = cx + rgX * u1 + upX * v1;
        float y1 = cy + rgY * u1 + upY * v1;
        float z1 = cz + rgZ * u1 + upZ * v1;
        float x2 = cx + rgX * u2 + upX * v2;
        float y2 = cy + rgY * u2 + upY * v2;
        float z2 = cz + rgZ * u2 + upZ * v2;
        float x3 = cx + rgX * u3 + upX * v3;
        float y3 = cy + rgY * u3 + upY * v3;
        float z3 = cz + rgZ * u3 + upZ * v3;
        float x4 = cx + rgX * u4 + upX * v4;
        float y4 = cy + rgY * u4 + upY * v4;
        float z4 = cz + rgZ * u4 + upZ * v4;

        b.vertex(m, x1, y1, z1).color(r, g, bl, alphaA).endVertex();
        b.vertex(m, x2, y2, z2).color(r, g, bl, alphaA).endVertex();
        b.vertex(m, x3, y3, z3).color(r, g, bl, alphaB).endVertex();

        b.vertex(m, x1, y1, z1).color(r, g, bl, alphaA).endVertex();
        b.vertex(m, x3, y3, z3).color(r, g, bl, alphaB).endVertex();
        b.vertex(m, x4, y4, z4).color(r, g, bl, alphaB).endVertex();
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

    // 癫火丝绕身体一圈，做成 billboard 会全部正对相机、没了环绕感，所以用十字双面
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

    private static void drawDisc(BufferBuilder b, Matrix4f m,
                                 float cx, float cy, float cz, float radius, int segments,
                                 float r, float g, float bl, float centerAlpha) {
        if (centerAlpha <= 0.004f || radius <= 1.0e-4f) {
            return;
        }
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

    private static float easeOutCubic(float t) {
        float inv = 1f - t;
        return 1f - inv * inv * inv;
    }
}
