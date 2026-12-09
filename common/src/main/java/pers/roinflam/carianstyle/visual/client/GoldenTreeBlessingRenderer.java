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
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import javax.annotation.Nullable;
import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 三个祝福都是攻击或被攻击就触发，团战里几乎人人挂着、多半三重叠加，是顶点和分配最多的渲染器。
// 削减时随机分布的元素（金叶、星芒）只砍尾部，种子不变位置就不变；角度均布的（根须、刻度、射线）按步长抽，角度基准用原始总数。
// 颜色和金叶坐标都走复用缓冲，绘制时不分配。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class GoldenTreeBlessingRenderer {

    // 不能大于 SharedEntityQuery.QUERY_RANGE，否则会漏掉实体
    private static final double CULL = 48.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);
    private static final float Y_OFFSET = 0.02f;
    private static final int MOTE_SEGMENTS = 10;
    private static final long START_MILLIS = System.currentTimeMillis();

    // 固定 6 点，不随 LOD 变；改它要连 emitLeafMote 里展开的代码一起改
    private static final int LEAF_POINTS = 6;

    // 4 段还是个饱满的菱形柔光块，再少就露馅
    private static final int MOTE_SEGMENTS_MIN = 4;
    private static final int HALO_SEGMENTS_MIN = 8;
    private static final int RING_SEGMENTS_MIN = 10;
    private static final float GLOW_OUTER_KEEP_THRESHOLD = 0.55f;
    private static final float DESCENDING_KEEP_THRESHOLD = 0.5f;
    private static final float SPARKLE_KEEP_THRESHOLD = 0.45f;
    private static final float ROOT_BRANCH_KEEP_THRESHOLD = 0.6f;

    private static final int HOLY_GOLD = 0xFFC23A;
    private static final int HOLY_WHITE = 0xFFF6DC;
    private static final int HOLY_DEEP = 0xB8791A;
    private static final int HOLY_SHIELD = 0xF2F7FF;

    // C_ 开头的是类加载时解包好的常量数组，只读：误当 VisualColor.*Into 的 dst 传进去，配色就永久被改掉了。
    // HOLY_GOLD 只当插值起点用（参数是 int），所以没有 C_ 常量。
    private static final float[] C_HOLY_WHITE = VisualColor.constant(HOLY_WHITE);
    private static final float[] C_HOLY_DEEP = VisualColor.constant(HOLY_DEEP);
    private static final float[] C_HOLY_SHIELD = VisualColor.constant(HOLY_SHIELD);

    // 写入后要马上用掉，不能跨调用留着；各 draw 方法依次调用、互不嵌套，一个缓冲够用。只在渲染线程用。
    // 例外是 drawRootVeins，主题色要横跨整个根须循环，见那里。
    private static final float[] SCRATCH = new float[VisualColor.RGB];

    // 只能在 emitLeafMote 里用，写满就画、画完不再引用；它不可重入，只在渲染线程调。
    // 上升和飘落金叶都用它，但是依次调用，不会互相踩。别的元素要坐标缓冲另开一组。
    private static final float[] LEAF_WX = new float[LEAF_POINTS];

    private static final float[] LEAF_WY = new float[LEAF_POINTS];

    private static final float[] LEAF_WZ = new float[LEAF_POINTS];

    private static final int HALO_SEGMENTS = 28;
    private static final float HALO_RADIUS_FACTOR = 0.9f;
    private static final float HALO_BASE_ALPHA = 0.24f;
    private static final float HALO_STACK_RADIUS_STEP = 0.10f;
    private static final float HALO_STACK_ALPHA_STEP = 0.3f;

    private static final float GLOW_HEIGHT_FACTOR = 0.55f;
    private static final float GLOW_SIZE_FACTOR = 0.5f;
    private static final float GLOW_BASE_ALPHA = 0.4f;
    private static final float GLOW_STACK_ALPHA_STEP = 0.18f;
    private static final float GLOW_PULSE_SPEED = 1.3f;

    private static final int BASE_MOTES = 9;
    private static final int BLESSING_EXTRA_MOTES = 4;
    private static final int MOTE_STACK_STEP = 4;
    private static final float RISE_SPEED = 0.16f;
    private static final float MOTE_SIZE = 0.09f;
    private static final float RISE_HEIGHT_FACTOR = 1.3f;
    private static final float SPREAD_FACTOR = 0.6f;
    private static final float MOTE_STACK_ALPHA_STEP = 0.25f;
    private static final float LEAF_SPIN_SPEED = 2.2f;

    private static final int RUNE_TICK_COUNT = 12;
    private static final float RUNE_ROT_SPEED = 0.25f;
    private static final float RUNE_BASE_ALPHA = 0.6f;
    private static final float RUNE_STACK_ALPHA_STEP = 0.12f;

    private static final float CROSS_PULSE_SPEED = 2.0f;

    private static final int ROOT_MAIN_COUNT = 5;
    private static final int ROOT_STACK_STEP = 1;
    private static final float ROOT_LENGTH_FACTOR = 0.95f;
    private static final int ROOT_SEGMENTS = 4;
    // 少于 2 段就不成根了
    private static final int ROOT_SEGMENTS_MIN = 2;
    private static final float ROOT_BRANCH_LENGTH_RATIO = 0.45f;
    private static final float ROOT_BASE_ALPHA = 0.42f;
    private static final float ROOT_STACK_ALPHA_STEP = 0.1f;

    private static final float VOW_PULSE_SPEED = 3.0f;

    private static final int SHIELD_SEGMENTS = 32;
    private static final float SHIELD_PULSE_SPEED = 1.6f;

    private static final int SPARKLE_COUNT = 6;
    private static final int SPARKLE_STACK_STEP = 2;
    private static final float SPARKLE_ORBIT_SPEED = 0.4f;

    private static final float PULSE_PERIOD = 1.8f;
    private static final int PULSE_WAVE_COUNT = 2;
    private static final float PULSE_MAX_RADIUS_FACTOR = 2.0f;
    private static final int PULSE_RAY_COUNT = 12;

    private GoldenTreeBlessingRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 开关判断放在实体查询之前：放进循环里只省得掉绘制，查询和遍历照样要付
        if (!VisualToggle.isEnabled(VisualEffectType.GOLDEN_TREE)) {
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

        MobEffect vow = CarianStylePotion.GOLDEN_VOW.get();
        MobEffect blessing = CarianStylePotion.BLESSING_OF_THE_ERDTREE.get();
        MobEffect protection = CarianStylePotion.PROTECTION_OF_THE_ERDTREE.get();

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
            if (!hasAnyBlessing(entity, vow, blessing, protection)) {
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

            boolean hasVow = vow != null && entity.hasEffect(vow);
            boolean hasBlessing = blessing != null && entity.hasEffect(blessing);
            boolean hasProtection = protection != null && entity.hasEffect(protection);
            int activeCount = (hasVow ? 1 : 0) + (hasBlessing ? 1 : 0) + (hasProtection ? 1 : 0);

            float width = entity.getBbWidth();
            float height = entity.getBbHeight();

            float rx = (float) dx;
            float ryFoot = (float) dy;
            float rz = (float) dz;

            drawGoldenHalo(builder, matrix, rx, ryFoot + Y_OFFSET, rz, width, time, entity.getId(),
                    activeCount, detail);
            drawRootVeins(builder, matrix, rx, ryFoot + Y_OFFSET, rz, width, time, entity.getId(),
                    activeCount, detail);
            drawRuneRing(builder, matrix, rx, ryFoot + Y_OFFSET, rz, width, time, entity.getId(),
                    activeCount, detail);
            drawCrossEmblem(builder, matrix, rx, ryFoot + Y_OFFSET, rz, width, time, entity.getId(), activeCount);
            drawRadiantGlow(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(), activeCount,
                    rightX, rightY, rightZ, upX, upY, upZ, detail);
            drawRisingMotes(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(), hasBlessing,
                    activeCount, rightX, rightY, rightZ, upX, upY, upZ, detail);
            if (VisualLod.keepLayer(detail, DESCENDING_KEEP_THRESHOLD)) {
                drawDescendingMotes(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(), activeCount,
                        rightX, rightY, rightZ, upX, upY, upZ, detail);
            }

            if (hasVow) {
                drawVowCore(builder, matrix, rx, ryFoot, rz, height, time, entity.getId(),
                        rightX, rightY, rightZ, upX, upY, upZ, detail);
            }
            if (hasProtection) {
                drawProtectionShield(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(), detail);
            }
            if (VisualLod.keepLayer(detail, SPARKLE_KEEP_THRESHOLD)) {
                drawSparkles(builder, matrix, rx, ryFoot + Y_OFFSET, rz, width, time, entity.getId(), activeCount,
                        rightX, rightY, rightZ, upX, upY, upZ, detail);
            }
            if (activeCount >= 3) {
                drawRadiantPulse(builder, matrix, rx, ryFoot + Y_OFFSET, rz, width, time, entity.getId(), detail);
            }
        }
    }

    private static boolean hasAnyBlessing(LivingEntity entity,
                                          @Nullable MobEffect vow,
                                          @Nullable MobEffect blessing,
                                          @Nullable MobEffect protection) {
        if (vow != null && entity.hasEffect(vow)) {
            return true;
        }
        if (blessing != null && entity.hasEffect(blessing)) {
            return true;
        }
        return protection != null && entity.hasEffect(protection);
    }

    private static void drawGoldenHalo(BufferBuilder b, Matrix4f m,
                                       float cx, float cy, float cz, float width,
                                       float time, int seedId, int activeCount, float detail) {
        float stackAlphaMul = 1f + (activeCount - 1) * HALO_STACK_ALPHA_STEP;
        float stackRadiusMul = 1f + (activeCount - 1) * HALO_STACK_RADIUS_STEP;
        float breath = 0.85f + 0.15f * Mth.sin(time * 1.1f + seedId * 0.5f);
        float radius = width * HALO_RADIUS_FACTOR * stackRadiusMul * breath;

        int segments = VisualLod.scaleSegments(HALO_SEGMENTS, HALO_SEGMENTS_MIN, detail);

        VisualColor.lerpInto(SCRATCH, HOLY_GOLD, HOLY_WHITE, purityFactor(activeCount));
        drawDisc(b, m, cx, cy, cz, radius, segments, SCRATCH[0], SCRATCH[1], SCRATCH[2],
                clamp01(HALO_BASE_ALPHA * stackAlphaMul));

        drawDisc(b, m, cx, cy, cz, radius * 0.55f, segments, C_HOLY_DEEP[0], C_HOLY_DEEP[1], C_HOLY_DEEP[2],
                clamp01(HALO_BASE_ALPHA * stackAlphaMul * 0.55f));
    }

    // 主根按步长抽，截断前 N 条会全挤在同一侧。
    // 主题色写进 SCRATCH 后要横跨整个根须循环，drawRootBranch 只读；循环里要加写 SCRATCH 的逻辑就得改双缓冲。
    private static void drawRootVeins(BufferBuilder b, Matrix4f m,
                                      float cx, float cy, float cz, float width,
                                      float time, int seedId, int activeCount, float detail) {
        int mainCount = ROOT_MAIN_COUNT + (activeCount - 1) * ROOT_STACK_STEP;
        float maxLen = width * ROOT_LENGTH_FACTOR * (1f + (activeCount - 1) * 0.1f);
        float alpha = clamp01((ROOT_BASE_ALPHA + (activeCount - 1) * ROOT_STACK_ALPHA_STEP)
                * (0.75f + 0.25f * Mth.sin(time * 0.7f + seedId)));
        float hw = Math.max(0.02f, width * 0.012f);
        VisualColor.lerpInto(SCRATCH, HOLY_GOLD, HOLY_WHITE, purityFactor(activeCount));

        int drawnCount = VisualLod.scale(mainCount, detail);
        int step = Math.max(1, mainCount / drawnCount);
        int rootSegments = VisualLod.scaleSegments(ROOT_SEGMENTS, ROOT_SEGMENTS_MIN, detail);
        int depth = VisualLod.keepLayer(detail, ROOT_BRANCH_KEEP_THRESHOLD) ? 1 : 0;

        for (int i = 0; i < mainCount; i += step) {
            // 种子用原始下标 i，抽掉一些后留下的根须形状不变
            long s = seedFor(seedId, i + 2000);
            float baseAngle = i * (TAU / mainCount) + rngFloat(s) * 0.4f;
            s = rngNext(s);
            drawRootBranch(b, m, cx, cz, cy, baseAngle, maxLen, depth, hw, SCRATCH, alpha, s, rootSegments);
        }
    }

    // col 传进来的是 SCRATCH，这里和递归里都只能读，写了会把没画完的根须颜色改掉
    private static void drawRootBranch(BufferBuilder b, Matrix4f m, float cx, float cz, float cy,
                                       float angle, float length, int depth, float hw,
                                       float[] col, float alpha, long seed, int segments) {
        float px = cx, pz = cz;
        long s = seed;
        for (int i = 1; i <= segments; i++) {
            float t = (float) i / segments;
            s = rngNext(s);
            float wobble = (rngFloat(s) - 0.5f) * 0.35f;
            float ang = angle + wobble * t;
            float r = length * t;
            float x = cx + r * (float) Math.cos(ang);
            float z = cz + r * (float) Math.sin(ang);
            float segAlpha = alpha * (1f - t * 0.65f);
            float segHw = hw * (1f - t * 0.5f);
            lineF(b, m, px, pz, x, z, cy, segHw, col, segAlpha, segAlpha);
            px = x;
            pz = z;

            if (depth > 0 && i == segments / 2) {
                s = rngNext(s);
                float branchAngle = ang + (rngFloat(s) - 0.5f) * 1.7f;
                drawRootBranch(b, m, x, z, cy, branchAngle, length * ROOT_BRANCH_LENGTH_RATIO,
                        depth - 1, hw * 0.6f, col, alpha * 0.7f, s, segments);
            }
        }
    }

    private static void drawRuneRing(BufferBuilder b, Matrix4f m,
                                     float cx, float cy, float cz, float width,
                                     float time, int seedId, int activeCount, float detail) {
        float radius = width * HALO_RADIUS_FACTOR * 0.9f * (1f + (activeCount - 1) * HALO_STACK_RADIUS_STEP);
        float speedMul = 1f + (activeCount - 1) * 0.3f;
        float rot = time * RUNE_ROT_SPEED * speedMul + seedId * 0.3f;
        float alpha = clamp01(RUNE_BASE_ALPHA + (activeCount - 1) * RUNE_STACK_ALPHA_STEP);
        float hw = Math.max(0.022f, width * 0.01f);

        int drawnCount = VisualLod.scale(RUNE_TICK_COUNT, detail);
        int step = Math.max(1, RUNE_TICK_COUNT / drawnCount);

        for (int i = 0; i < RUNE_TICK_COUNT; i += step) {
            double base = rot + TAU * i / RUNE_TICK_COUNT;
            float ix = cx + (float) Math.cos(base) * radius * 0.85f;
            float iz = cz + (float) Math.sin(base) * radius * 0.85f;
            float ox = cx + (float) Math.cos(base) * radius;
            float oz = cz + (float) Math.sin(base) * radius;
            line(b, m, ix, iz, ox, oz, cy, hw, C_HOLY_WHITE, alpha);
        }
    }

    // 只有 12 个顶点、辨识度最高，不做 LOD 削减
    private static void drawCrossEmblem(BufferBuilder b, Matrix4f m,
                                        float cx, float cy, float cz, float width,
                                        float time, int seedId, int activeCount) {
        float pulse = 0.6f + 0.4f * Mth.sin(time * CROSS_PULSE_SPEED + seedId);
        float len = width * (0.36f + (activeCount - 1) * 0.06f);
        float hw = Math.max(0.032f, width * 0.016f) * (1f + (activeCount - 1) * 0.15f);
        float alpha = clamp01((0.55f + (activeCount - 1) * 0.12f) * pulse);

        line(b, m, cx - len, cz, cx + len, cz, cy, hw, C_HOLY_WHITE, alpha);
        line(b, m, cx, cz - len, cx, cz + len, cy, hw, C_HOLY_WHITE, alpha);
    }

    private static void drawRadiantGlow(BufferBuilder b, Matrix4f m,
                                        float cx, float cyFoot, float cz, float width, float height,
                                        float time, int seedId, int activeCount,
                                        float rightX, float rightY, float rightZ,
                                        float upX, float upY, float upZ, float detail) {
        float chestY = cyFoot + height * GLOW_HEIGHT_FACTOR;
        float pulse = 0.7f + 0.3f * Mth.sin(time * GLOW_PULSE_SPEED + seedId);
        float alpha = clamp01((GLOW_BASE_ALPHA + (activeCount - 1) * GLOW_STACK_ALPHA_STEP) * pulse);
        float size = width * GLOW_SIZE_FACTOR * (1f + (activeCount - 1) * 0.12f);

        int segments = VisualLod.scaleSegments(MOTE_SEGMENTS, MOTE_SEGMENTS_MIN, detail);

        // SCRATCH 要撑到外层和中层都画完，中间别写
        VisualColor.lerpInto(SCRATCH, HOLY_GOLD, HOLY_WHITE, 0.4f + purityFactor(activeCount) * 0.4f);

        if (VisualLod.keepLayer(detail, GLOW_OUTER_KEEP_THRESHOLD)) {
            emitSoftMote(b, m, cx, chestY, cz, size, SCRATCH[0], SCRATCH[1], SCRATCH[2], alpha * 0.45f,
                    rightX, rightY, rightZ, upX, upY, upZ, segments);
        }
        emitSoftMote(b, m, cx, chestY, cz, size * 0.55f, SCRATCH[0], SCRATCH[1], SCRATCH[2], alpha * 0.8f,
                rightX, rightY, rightZ, upX, upY, upZ, segments);
        emitSoftMote(b, m, cx, chestY, cz, size * 0.22f, C_HOLY_WHITE[0], C_HOLY_WHITE[1], C_HOLY_WHITE[2], alpha,
                rightX, rightY, rightZ, upX, upY, upZ, segments);
    }

    private static void drawRisingMotes(BufferBuilder b, Matrix4f m,
                                        float cx, float cyFoot, float cz, float width, float height,
                                        float time, int seedId, boolean hasBlessing, int activeCount,
                                        float rightX, float rightY, float rightZ,
                                        float upX, float upY, float upZ, float detail) {
        int baseCount = BASE_MOTES + (hasBlessing ? BLESSING_EXTRA_MOTES : 0) + (activeCount - 1) * MOTE_STACK_STEP;
        int count = VisualLod.scale(baseCount, detail);
        float alphaMul = 1f + (activeCount - 1) * MOTE_STACK_ALPHA_STEP;
        float riseHeight = height * RISE_HEIGHT_FACTOR;
        float spread = width * SPREAD_FACTOR;
        // 保留为 int：这是下方循环内逐片插值的起点，lerpInto 的 from 参数即接收 int
        int primary = lerpRgb(HOLY_GOLD, HOLY_WHITE, purityFactor(activeCount));

        for (int i = 0; i < count; i++) {
            long s = seedFor(seedId, i);
            float phase = rngFloat(s);
            s = rngNext(s);
            float ang = rngFloat(s) * TAU;
            s = rngNext(s);
            float radFactor = 0.3f + 0.7f * rngFloat(s);
            s = rngNext(s);
            float sizeRand = 0.7f + 0.6f * rngFloat(s);
            s = rngNext(s);
            float twPhase = rngFloat(s) * TAU;
            s = rngNext(s);
            float spinPhase = rngFloat(s) * TAU;

            float t = frac(time * RISE_SPEED + phase);

            float env;
            if (t < 0.15f) {
                env = t / 0.15f;
            } else if (t > 0.65f) {
                env = 1f - (t - 0.65f) / 0.35f;
            } else {
                env = 1f;
            }
            if (env <= 0f) {
                continue;
            }
            float twinkle = 0.7f + 0.3f * Mth.sin(time * 2.2f + twPhase);
            float alpha = clamp01(0.5f * env * twinkle * alphaMul);
            if (alpha <= 0.01f) {
                continue;
            }

            float curRad = spread * radFactor * (0.6f + 0.4f * t);
            float px = cx + (float) Math.cos(ang) * curRad;
            float pz = cz + (float) Math.sin(ang) * curRad;
            float py = cyFoot + t * riseHeight + Y_OFFSET;

            VisualColor.lerpInto(SCRATCH, primary, HOLY_WHITE, t);
            float size = MOTE_SIZE * sizeRand * (1.1f - 0.3f * t);
            float rot = time * LEAF_SPIN_SPEED + spinPhase;

            emitLeafMote(b, m, px, py, pz, size, rot, SCRATCH[0], SCRATCH[1], SCRATCH[2], alpha,
                    rightX, rightY, rightZ, upX, upY, upZ);
        }
    }

    private static void drawDescendingMotes(BufferBuilder b, Matrix4f m,
                                            float cx, float cyFoot, float cz, float width, float height,
                                            float time, int seedId, int activeCount,
                                            float rightX, float rightY, float rightZ,
                                            float upX, float upY, float upZ, float detail) {
        int baseCount = 8 + (activeCount - 1) * 3;
        int count = VisualLod.scale(baseCount, detail);
        float startHeight = height * 1.9f;
        float spread = width * 0.65f;

        for (int i = 0; i < count; i++) {
            long s = seedFor(seedId, i + 1200);
            float phase = rngFloat(s);
            s = rngNext(s);
            float ang = rngFloat(s) * TAU;
            s = rngNext(s);
            float radFactor = 0.3f + 0.7f * rngFloat(s);
            s = rngNext(s);
            float sizeRand = 0.6f + 0.7f * rngFloat(s);
            s = rngNext(s);
            float swayPhase = rngFloat(s) * TAU;
            s = rngNext(s);
            float spinPhase = rngFloat(s) * TAU;

            float t = frac(time * 0.1f + phase);

            float env;
            if (t < 0.1f) {
                env = t / 0.1f;
            } else if (t > 0.85f) {
                env = 1f - (t - 0.85f) / 0.15f;
            } else {
                env = 1f;
            }
            if (env <= 0f) {
                continue;
            }

            float sway = (float) Math.sin(time * 0.8f + swayPhase) * 0.15f;
            float curRad = spread * radFactor;
            float px = cx + (float) Math.cos(ang) * curRad + sway;
            float pz = cz + (float) Math.sin(ang) * curRad;
            float py = cyFoot + startHeight * (1f - t) + Y_OFFSET;

            float twinkle = 0.6f + 0.4f * Mth.sin(time * 3f + i * 1.1f);
            float alpha = clamp01(0.45f * env * twinkle);
            VisualColor.lerpInto(SCRATCH, HOLY_GOLD, HOLY_WHITE, 0.3f + 0.4f * twinkle);
            float size = 0.075f * sizeRand;
            float rot = time * (LEAF_SPIN_SPEED * 0.5f) + spinPhase;

            emitLeafMote(b, m, px, py, pz, size, rot, SCRATCH[0], SCRATCH[1], SCRATCH[2], alpha,
                    rightX, rightY, rightZ, upX, upY, upZ);
        }
    }

    private static void drawVowCore(BufferBuilder b, Matrix4f m,
                                    float cx, float cyFoot, float cz, float height,
                                    float time, int seedId,
                                    float rightX, float rightY, float rightZ,
                                    float upX, float upY, float upZ, float detail) {
        float chestY = cyFoot + height * 0.6f;
        float pulse = 0.6f + 0.4f * Mth.sin(time * VOW_PULSE_SPEED + seedId);
        float size = 0.15f + 0.05f * pulse;
        float alpha = 0.5f + 0.3f * pulse;
        int segments = VisualLod.scaleSegments(MOTE_SEGMENTS, MOTE_SEGMENTS_MIN, detail);
        emitSoftMote(b, m, cx, chestY, cz, size, C_HOLY_WHITE[0], C_HOLY_WHITE[1], C_HOLY_WHITE[2], alpha,
                rightX, rightY, rightZ, upX, upY, upZ, segments);
    }

    private static void drawProtectionShield(BufferBuilder b, Matrix4f m,
                                             float cx, float cyFoot, float cz, float width, float height,
                                             float time, int seedId, float detail) {
        float midY = cyFoot + height * 0.5f;
        float pulse = 0.5f + 0.5f * Mth.sin(time * SHIELD_PULSE_SPEED + seedId * 0.8f);
        float radius = width * 0.7f + 0.05f * pulse;
        int segments = VisualLod.scaleSegments(SHIELD_SEGMENTS, RING_SEGMENTS_MIN, detail);
        ringVertical(b, m, cx, cz, midY, radius, segments, 0.04f, C_HOLY_SHIELD, clamp01(0.32f * pulse + 0.14f));
    }

    private static void drawSparkles(BufferBuilder b, Matrix4f m,
                                     float cx, float cy, float cz, float width,
                                     float time, int seedId, int activeCount,
                                     float rightX, float rightY, float rightZ,
                                     float upX, float upY, float upZ, float detail) {
        float radius = width * HALO_RADIUS_FACTOR * 0.95f;
        float rot = time * SPARKLE_ORBIT_SPEED + seedId * 0.4f;
        int baseCount = SPARKLE_COUNT + (activeCount - 1) * SPARKLE_STACK_STEP;
        int segments = VisualLod.scaleSegments(MOTE_SEGMENTS, MOTE_SEGMENTS_MIN, detail);

        int drawnCount = VisualLod.scale(baseCount, detail);
        int step = Math.max(1, baseCount / drawnCount);

        for (int i = 0; i < baseCount; i += step) {
            double ang = rot + TAU * i / baseCount;
            float px = cx + (float) Math.cos(ang) * radius;
            float pz = cz + (float) Math.sin(ang) * radius;
            float twinkle = 0.4f + 0.6f * (0.5f + 0.5f * Mth.sin(time * 5f + i * 1.3f + seedId));
            float size = 0.045f + 0.025f * twinkle;
            emitSoftMote(b, m, px, cy + 0.05f, pz, size,
                    C_HOLY_WHITE[0], C_HOLY_WHITE[1], C_HOLY_WHITE[2], 0.75f * twinkle,
                    rightX, rightY, rightZ, upX, upY, upZ, segments);
        }
    }

    private static void drawRadiantPulse(BufferBuilder b, Matrix4f m,
                                         float cx, float cy, float cz, float width,
                                         float time, int seedId, float detail) {
        int segments = VisualLod.scaleSegments(HALO_SEGMENTS, RING_SEGMENTS_MIN, detail);

        for (int i = 0; i < PULSE_WAVE_COUNT; i++) {
            float phase = (float) i / PULSE_WAVE_COUNT;
            float t = frac(time / PULSE_PERIOD + phase + seedId * 0.05f);
            float radius = width * PULSE_MAX_RADIUS_FACTOR * easeOutCubic(t);
            float alpha = clamp01((1f - t) * 0.45f);
            if (alpha <= 0.01f || radius <= 0.05f) {
                continue;
            }
            ringVertical(b, m, cx, cz, cy, radius, segments, 0.07f, C_HOLY_WHITE, alpha);

            if (i == 0) {
                float hw = Math.max(0.035f, width * 0.016f);
                int drawnRays = VisualLod.scale(PULSE_RAY_COUNT, detail);
                int rayStep = Math.max(1, PULSE_RAY_COUNT / drawnRays);
                for (int r = 0; r < PULSE_RAY_COUNT; r += rayStep) {
                    float rayLen = radius * ((r % 2 == 0) ? 1f : 0.6f);
                    double ang = TAU * r / PULSE_RAY_COUNT + seedId * 0.3f;
                    float ox = cx + (float) Math.cos(ang) * rayLen;
                    float oz = cz + (float) Math.sin(ang) * rayLen;
                    line(b, m, cx, cz, ox, oz, cy, hw, C_HOLY_WHITE, alpha * 0.6f);
                }
            }
        }
    }

    private static void ringVertical(BufferBuilder b, Matrix4f m,
                                     float cx, float cz, float cy, float radius, int segments,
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

    private static void line(BufferBuilder b, Matrix4f m,
                             float x1, float z1, float x2, float z2, float y,
                             float hw, float[] col, float alpha) {
        lineF(b, m, x1, z1, x2, z2, y, hw, col, alpha, alpha);
    }

    // 两端共用一个颜色数组，只有 alpha 不同，所以 SCRATCH 一个缓冲就够
    private static void lineF(BufferBuilder b, Matrix4f m,
                              float x1, float z1, float x2, float z2, float y,
                              float hw, float[] col, float a1, float a2) {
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

        b.vertex(m, ax1, y, az1).color(col[0], col[1], col[2], a1).endVertex();
        b.vertex(m, bx1, y, bz1).color(col[0], col[1], col[2], a2).endVertex();
        b.vertex(m, bx2, y, bz2).color(col[0], col[1], col[2], a2).endVertex();

        b.vertex(m, ax1, y, az1).color(col[0], col[1], col[2], a1).endVertex();
        b.vertex(m, bx2, y, bz2).color(col[0], col[1], col[2], a2).endVertex();
        b.vertex(m, ax2, y, az2).color(col[0], col[1], col[2], a1).endVertex();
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

    // 轮廓点固定 6 个、不参与 LOD，再少就不成叶形，金叶只靠减片数来削。
    // 世界坐标写进 LEAF_WX / WY / WZ；本方法不可重入、只在渲染线程调，复用才安全。
    private static void emitLeafMote(BufferBuilder b, Matrix4f m,
                                     float cx, float cy, float cz, float size, float rot,
                                     float r, float g, float bl, float alpha,
                                     float rightX, float rightY, float rightZ,
                                     float upX, float upY, float upZ) {
        // 顶端拉长、底端略短、腰最宽，看着是水滴 / 杏仁形的叶子
        final float l0u = 0f, l0v = size * 1.3f;
        final float l1u = size * 0.55f, l1v = size * 0.35f;
        final float l2u = size * 0.4f, l2v = -size * 0.7f;
        final float l3u = 0f, l3v = -size * 1.1f;
        final float l4u = -size * 0.4f, l4v = -size * 0.7f;
        final float l5u = -size * 0.55f, l5v = size * 0.35f;

        final float cosR = (float) Math.cos(rot);
        final float sinR = (float) Math.sin(rot);

        final float[] wx = LEAF_WX;
        final float[] wy = LEAF_WY;
        final float[] wz = LEAF_WZ;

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

        for (int i = 0; i < LEAF_POINTS; i++) {
            int j = (i + 1) % LEAF_POINTS;
            b.vertex(m, cx, cy, cz).color(r, g, bl, alpha).endVertex();
            b.vertex(m, wx[i], wy[i], wz[i]).color(r, g, bl, 0f).endVertex();
            b.vertex(m, wx[j], wy[j], wz[j]).color(r, g, bl, 0f).endVertex();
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

    private static float clamp01(float v) {
        if (v < 0f) {
            return 0f;
        }
        return Math.min(v, 1f);
    }

    private static float purityFactor(int activeCount) {
        return clamp01((activeCount - 1) * 0.35f);
    }

    // drawRisingMotes 的 primary 要用 int 当 lerpInto 的起点，所以还留着；每实体每帧只调一次，不分配
    private static int lerpRgb(int from, int to, float t) {
        t = clamp01(t);
        int fr = (from >> 16) & 0xFF, fg = (from >> 8) & 0xFF, fb = from & 0xFF;
        int tr = (to >> 16) & 0xFF, tg = (to >> 8) & 0xFF, tb = to & 0xFF;
        int r = Math.round(fr + (tr - fr) * t);
        int g = Math.round(fg + (tg - fg) * t);
        int bl = Math.round(fb + (tb - fb) * t);
        return (r << 16) | (g << 8) | bl;
    }
}
