package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import org.joml.Matrix4f;
import pers.roinflam.carianstyle.utils.Reference;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.client.ClientTickEvent;
import pers.roinflam.carianstyle.platform.Services;

// 第一人称、第三人称分别由 MixinItemInHandRenderer、MixinItemInHandLayer 调进来，两边画法一致；几何由 ShieldWardShape 按模型烘焙一次，这里每帧只填顶点。
// 拿在手上就画、不用举盾，是常驻开销。近处嫌贵可以把 ShieldWardShape.RES 从 16 降到 12，或把 BACK_OUTLINE_RATIO 设成 0。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class ShieldWardRenderer {

    private static final String SCHOLAR_SHIELD_ID = "scholar_shield";
    private static final String IMMUTABLE_SHIELD_ID = "immutable_shield";

    private static final float TAU = (float) (Math.PI * 2.0);

    // 用差值再转 float：currentTimeMillis()/1000f 约 1.7e9，超出 float 精度，逐帧算出来一样，动画不动
    private static final long START_MILLIS = System.currentTimeMillis();

    // 12 格：近战交手距离内保持完整。再远轮廓分不清形状，又是最贵的部分，只留亮线和发光晕表明颜色
    private static final float SIMPLIFY_DISTANCE = 12f;
    private static final double SIMPLIFY_DISTANCE_SQR = SIMPLIFY_DISTANCE * SIMPLIFY_DISTANCE;

    private static final float CULL_DISTANCE = 40f;
    private static final double CULL_DISTANCE_SQR = CULL_DISTANCE * CULL_DISTANCE;

    // 取 0.75 要高于 VisualLod.NEAR_FLOOR 的 0.70：贴脸的目标细节系数不会低于 0.70，阈值再低，近处的盾永远简化不了，而它们正是顶点量的大头
    private static final float DETAIL_LOD_THRESHOLD = 0.75f;

    private static final float HALO_LOD_THRESHOLD = 0.55f;

    private static final float BACK_OUTLINE_LOD_THRESHOLD = 0.50f;

    // 约 0.6 个模型单位；嫌护鞘比盾大一圈就调小，0.022 左右会贴得紧很多
    private static final float SHELL_MARGIN = 0.038f;
    // 不能取 0：余量为 0 时护鞘和盾面共面，会 z-fighting
    private static final float MARGIN_FLOOR_RATIO = 0.18f;

    private static final float APPEAR_SECONDS = 0.3f;
    // 免得卡一下之后一帧就把展开动画跳完
    private static final float MAX_STEP_SECONDS = 0.1f;

    private static final int MANA_CORE = 0xE4F2FF;
    private static final int MANA_MAIN = 0x4E9BFF;
    private static final int GOLD_CORE = 0xFFF3D2;
    private static final int GOLD_MAIN = 0xF0C246;

    private static final float SWITCH_PERIOD_SECONDS = 5f;
    private static final float SWITCH_OMEGA = TAU / SWITCH_PERIOD_SECONDS;

    private static final float FACE_ALPHA = 0.2f;
    private static final float RIM_ALPHA = 0.55f;
    private static final float RIM_BACK_RATIO = 0.35f;
    private static final float OUTLINE_ALPHA = 0.85f;
    // 斜看时前后两圈会分成两条平行亮线；不想要就设 0，还能省掉一整遍描边
    private static final float BACK_OUTLINE_RATIO = 0.5f;
    private static final float OUTLINE_HALF = 0.016f;

    private static final float HALO_WIDTH = 0.07f;
    private static final float HALO_ALPHA = 0.3f;

    private static final int SPARK_COUNT = 3;
    private static final float SPARK_ARM = 0.075f;
    private static final float SPARK_HALF = 0.008f;
    private static final float SPARK_ALPHA = 0.95f;
    private static final float SPARK_PERIOD_SECONDS = 1.9f;
    private static final float SPARK_OMEGA = TAU / SPARK_PERIOD_SECONDS;

    private static final float GLINT_PERIOD = 0.62f;
    private static final float GLINT_SPEED = 0.42f;
    // 和第一层不成整数比，叠出来才不像单调的扫描线
    private static final float GLINT_SPEED_2 = -0.27f;
    private static final float GLINT_STRENGTH = 0.75f;
    private static final float GLINT_SECOND_WEIGHT = 0.6f;
    private static final float GLINT_CUTOFF = 0.03f;
    // 面片贪心合并过，大小不均，按矩形四角取辉光会把大块里的条纹拉糊，所以渲染时按固定步长再切一遍
    private static final float GLINT_STEP = 0.12f;
    private static final int GLINT_MAX_SPLIT = 8;

    private static final float BREATH_SPEED = 1.5f;

    // 默认只画模型 +Z 那面，任何角度表现一致，代价是从背面看只有描边和侧缘。
    // 有的物品手持参数会把模型整个转过去，+Z 背对观察者时正面也看不到膜；遇到这种改成 true，面片和辉光的顶点翻倍。
    private static final boolean FILM_BOTH_SIDES = false;

    // 辉光要压在面片上、闪点压在辉光上；只要大到不 z-fighting 就够，太大分层会看得出来
    private static final float LAYER_STEP = 0.0015f;

    // 十字落在盾牌中心说明变换链没错，问题在轮廓数据；十字跟着护鞘一起跑偏就是变换本身错了。
    // 排查完改回 false。
    private static final boolean DEBUG_ORIGIN_MARKER = false;
    private static final float[] DEBUG_MARKER_COLOR = {1f, 0.12f, 0.12f};
    private static final float DEBUG_MARKER_ARM = 0.16f;
    private static final float DEBUG_MARKER_HALF = 0.012f;

    // C_ 开头的是类加载时解包好的常量数组，只读：当插值的 dst 传进去会永久污染这个配色
    private static final float[] C_MANA_CORE = VisualColor.constant(MANA_CORE);
    private static final float[] C_MANA_MAIN = VisualColor.constant(MANA_MAIN);
    private static final float[] C_GOLD_CORE = VisualColor.constant(GOLD_CORE);
    private static final float[] C_GOLD_MAIN = VisualColor.constant(GOLD_MAIN);

    // 只在渲染线程用、不跨帧持有，所以能复用
    private static final float[] MIX_CORE = new float[3];
    private static final float[] MIX_MAIN = new float[3];

    private static Enchantment scholarCache;
    private static boolean scholarResolved;
    private static Enchantment immutableCache;
    private static boolean immutableResolved;

    // 键用实体 id × 16 + 显示上下文序号：主手副手可能各挂一面附魔盾，共用一条会让展开速度翻倍；ItemDisplayContext 序号小于 16，不会串到相邻实体
    private static final Map<Integer, WardState> STATE = new HashMap<>();

    private static final long STATE_EXPIRY_MS = 3000L;

    private static final class WardState {
        float value;
        long lastUpdate;
    }

    private ShieldWardRenderer() {
    }

    // 不要求举盾，拿在手上就画；只有两个手持物品渲染的 Mixin 会调进来，物品栏、掉落物、展示框走不到这里。
    // 调用时 PoseStack 要还在手臂空间（两个 Mixin 都注入在 popPose 之前），这里自己套物品模型变换、自己配平 push / pop。
    public static void renderOnItem(LivingEntity entity, ItemStack stack,
                                    ItemDisplayContext displayContext, boolean leftHand,
                                    PoseStack poseStack, MultiBufferSource buffer) {
        // 放在最前面：每个持盾实体每帧都会调进来，后面紧跟两次 getItemEnchantmentLevel 要解析 NBT
        if (!VisualToggle.isEnabled(VisualEffectType.SHIELD_WARD)) {
            return;
        }

        if (stack.isEmpty() || !stack.isEnchanted()) {
            return;
        }

        Enchantment scholar = resolveScholar();
        Enchantment immutable = resolveImmutable();
        boolean hasScholar = scholar != null
                && EnchantmentHelper.getItemEnchantmentLevel(scholar, stack) > 0;
        boolean hasImmutable = immutable != null
                && EnchantmentHelper.getItemEnchantmentLevel(immutable, stack) > 0;
        if (!hasScholar && !hasImmutable) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }

        boolean firstPerson = displayContext == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                || displayContext == ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
        boolean detailed = true;
        // 第一人称不参与拥挤降级：只有一个，砍它省不下什么，却是玩家最常看的
        float lod = 1f;
        if (!firstPerson) {
            double distSqr = cameraDistanceSqr(mc, entity);
            if (distSqr > CULL_DISTANCE_SQR) {
                // 这里提前返回不推进状态机，条目会过期，重新靠近时从头展开一次
                return;
            }
            // 用 countInstanceEarly 不用 countInstance：这里跑在实体渲染阶段，早于 VisualBatch 开批次，后者的计数会被同帧的复位清零
            VisualLod.countInstanceEarly();
            lod = VisualLod.detail(distSqr);
            detailed = distSqr <= SIMPLIFY_DISTANCE_SQR && lod >= DETAIL_LOD_THRESHOLD;
        }

        int stateKey = entity.getId() * 16 + displayContext.ordinal();
        float value = advanceState(stateKey);
        if (value <= 0.004f) {
            return;
        }

        BakedModel model = mc.getItemRenderer().getModel(stack, entity.level(), entity, entity.getId());
        if (model == null) {
            return;
        }
        ShieldWardShape.Baked shape = ShieldWardShape.of(model, stack, displayContext);
        if (shape.halfWidth <= 0.005f || shape.halfHeight <= 0.005f) {
            return;
        }

        poseStack.pushPose();
        try {
            // 和原版 ItemRenderer.render 的前两步一致，BEWLR 路径也走这两步
            Services.client().applyItemTransform(model, displayContext, poseStack, leftHand);
            poseStack.translate(-0.5f, -0.5f, -0.5f);
            // 烘焙出来的坐标都是相对物品几何中心的
            poseStack.translate(shape.centerX, shape.centerY, 0f);

            // 余量绕中心整体缩放：按边外扩会在凸角处裂开，缩放不会
            float margin = SHELL_MARGIN * (MARGIN_FLOOR_RATIO + (1f - MARGIN_FLOOR_RATIO) * value);
            float sx = (shape.halfWidth + margin) / shape.halfWidth;
            float sy = (shape.halfHeight + margin) / shape.halfHeight;
            poseStack.scale(sx, sy, 1f);

            VertexConsumer vc = buffer.getBuffer(CarianStyleRenderTypes.SHIELD_WARD);
            Matrix4f matrix = poseStack.last().pose();
            float time = (System.currentTimeMillis() - START_MILLIS) / 1000f;
            int seedId = entity.getId();

            float blend = resolveBlend(hasScholar, hasImmutable, time, seedId);
            mixPalette(blend);
            drawWard(vc, matrix, shape, value, time, seedId, detailed, margin, lod);
        } finally {
            // 无论中途发生什么都必须配平，否则整个实体渲染的姿态栈会错乱
            poseStack.popPose();
        }
    }

    private static double cameraDistanceSqr(Minecraft mc, LivingEntity entity) {
        Camera camera = mc.gameRenderer.getMainCamera();
        if (camera == null) {
            return 0.0;
        }
        Vec3 pos = camera.getPosition();
        return entity.distanceToSqr(pos.x, pos.y, pos.z);
    }

    // 调用前要先调 mixPalette，配色从 MIX_CORE / MIX_MAIN 取，里面留的可能是上一面盾的颜色
    private static void drawWard(VertexConsumer vc, Matrix4f m, ShieldWardShape.Baked shape,
                                 float value, float time, int seedId,
                                 boolean detailed, float margin, float lod) {
        float zf = shape.frontZ + margin;
        float zb = shape.backZ - margin;
        float alpha = value;
        float breath = 0.88f + 0.12f * Mth.sin(time * BREATH_SPEED + seedId * 0.7f);

        float[] edges = detailed ? shape.edges : shape.boxEdges;

        // 外侧在哪一面由烘焙时定，两条取几何的路结论相反，见 Baked#filmOnFront
        float outerZ = shape.filmOnFront ? zf : zb;
        float innerZ = shape.filmOnFront ? zb : zf;
        // 叠层方向要背离盾面，膜的各层才是往外堆而不是往盾里陷
        float step = shape.filmOnFront ? LAYER_STEP : -LAYER_STEP;

        if (VisualLod.keepLayer(lod, HALO_LOD_THRESHOLD)) {
            drawHalo(vc, m, edges, outerZ, MIX_MAIN, HALO_ALPHA * alpha * breath);
        }

        if (detailed) {
            drawFilm(vc, m, shape, outerZ, step, alpha, time, seedId);
            if (FILM_BOTH_SIDES) {
                drawFilm(vc, m, shape, innerZ, -step, alpha, time, seedId);
            }
        }

        drawRim(vc, m, edges, outerZ, innerZ, MIX_CORE,
                RIM_ALPHA * alpha * breath, RIM_ALPHA * RIM_BACK_RATIO * alpha);
        drawOutline(vc, m, edges, outerZ, MIX_CORE, OUTLINE_ALPHA * alpha * breath);
        if (VisualLod.keepLayer(lod, BACK_OUTLINE_LOD_THRESHOLD)) {
            drawOutline(vc, m, edges, innerZ, MIX_MAIN,
                    OUTLINE_ALPHA * BACK_OUTLINE_RATIO * alpha * breath);
        }

        if (DEBUG_ORIGIN_MARKER) {
            drawOriginMarker(vc, m, outerZ + step * 8f);
        }
    }

    private static void drawOriginMarker(VertexConsumer vc, Matrix4f m, float z) {
        line(vc, m, -DEBUG_MARKER_ARM, 0f, DEBUG_MARKER_ARM, 0f,
                z, DEBUG_MARKER_HALF, DEBUG_MARKER_COLOR, 1f, 1f);
        line(vc, m, 0f, -DEBUG_MARKER_ARM, 0f, DEBUG_MARKER_ARM,
                z, DEBUG_MARKER_HALF, DEBUG_MARKER_COLOR, 1f, 1f);
    }

    // 面片、辉光、闪点要按这个顺序逐层往外叠一点，不然后画的会被先画的糊掉；背面那层 step 传负值
    private static void drawFilm(VertexConsumer vc, Matrix4f m, ShieldWardShape.Baked shape,
                                 float baseZ, float step, float alpha, float time, int seedId) {
        drawFace(vc, m, shape, baseZ, MIX_MAIN, FACE_ALPHA * alpha);
        drawGlint(vc, m, shape, baseZ + step, MIX_CORE,
                GLINT_STRENGTH * alpha, time, seedId * 0.137f);
        drawSparks(vc, m, shape, baseZ + step * 2f, MIX_CORE,
                SPARK_ALPHA * alpha, time, seedId);
    }

    private static void drawFace(VertexConsumer vc, Matrix4f m, ShieldWardShape.Baked shape,
                                 float z, float[] col, float baseAlpha) {
        if (baseAlpha <= 0.004f) {
            return;
        }
        float[] r = shape.faceRects;
        for (int i = 0; i + ShieldWardShape.RECT_STRIDE <= r.length; i += ShieldWardShape.RECT_STRIDE) {
            float x0 = r[i], y0 = r[i + 1], x1 = r[i + 2], y1 = r[i + 3];
            quad3(vc, m,
                    x0, y0, z, shade(r[i + 4], baseAlpha),
                    x1, y0, z, shade(r[i + 5], baseAlpha),
                    x1, y1, z, shade(r[i + 6], baseAlpha),
                    x0, y1, z, shade(r[i + 7], baseAlpha),
                    col);
        }
    }

    // 平方曲线让实的部分集中在贴边一小圈，中间大片通透；线性衰减整片半亮，像毛玻璃
    private static float shade(float edge, float baseAlpha) {
        return baseAlpha * (0.5f + 1.3f * edge * edge);
    }

    private static void drawGlint(VertexConsumer vc, Matrix4f m, ShieldWardShape.Baked shape,
                                  float z, float[] col, float strength, float time, float seed) {
        if (strength <= 0.004f) {
            return;
        }
        float[] r = shape.faceRects;
        for (int i = 0; i + ShieldWardShape.RECT_STRIDE <= r.length; i += ShieldWardShape.RECT_STRIDE) {
            float rx0 = r[i], ry0 = r[i + 1], rx1 = r[i + 2], ry1 = r[i + 3];
            int nx = clampSplit((rx1 - rx0) / GLINT_STEP);
            int ny = clampSplit((ry1 - ry0) / GLINT_STEP);
            float stepX = (rx1 - rx0) / nx;
            float stepY = (ry1 - ry0) / ny;

            for (int gy = 0; gy < ny; gy++) {
                float y0 = ry0 + stepY * gy;
                float y1 = y0 + stepY;
                for (int gx = 0; gx < nx; gx++) {
                    float x0 = rx0 + stepX * gx;
                    float x1 = x0 + stepX;
                    float g00 = glint(x0, y0, time, seed);
                    float g10 = glint(x1, y0, time, seed);
                    float g11 = glint(x1, y1, time, seed);
                    float g01 = glint(x0, y1, time, seed);
                    float peak = Math.max(Math.max(g00, g10), Math.max(g11, g01));
                    if (peak <= GLINT_CUTOFF) {
                        continue;
                    }
                    quad3(vc, m,
                            x0, y0, z, g00 * strength,
                            x1, y0, z, g10 * strength,
                            x1, y1, z, g11 * strength,
                            x0, y1, z, g01 * strength,
                            col);
                }
            }
        }
    }

    private static int clampSplit(float raw) {
        int n = (int) Math.ceil(raw);
        if (n < 1) {
            return 1;
        }
        return Math.min(GLINT_MAX_SPLIT, n);
    }

    private static void drawRim(VertexConsumer vc, Matrix4f m, float[] edges,
                                float zNear, float zFar, float[] col,
                                float alphaFront, float alphaBack) {
        if (alphaFront <= 0.004f && alphaBack <= 0.004f) {
            return;
        }
        for (int i = 0; i + ShieldWardShape.EDGE_STRIDE <= edges.length; i += ShieldWardShape.EDGE_STRIDE) {
            float x0 = edges[i], y0 = edges[i + 1];
            float x1 = edges[i + 2], y1 = edges[i + 3];
            quad3(vc, m,
                    x0, y0, zFar, alphaBack,
                    x0, y0, zNear, alphaFront,
                    x1, y1, zNear, alphaFront,
                    x1, y1, zFar, alphaBack, col);
        }
    }

    private static void drawOutline(VertexConsumer vc, Matrix4f m, float[] edges,
                                    float z, float[] col, float alpha) {
        if (alpha <= 0.004f) {
            return;
        }
        for (int i = 0; i + ShieldWardShape.EDGE_STRIDE <= edges.length; i += ShieldWardShape.EDGE_STRIDE) {
            line(vc, m, edges[i], edges[i + 1], edges[i + 2], edges[i + 3],
                    z, OUTLINE_HALF, col, alpha, alpha);
        }
    }

    // 每条边段各自沿法线外铺，凸角处相邻两片之间会有楔形缺口；外沿不透明度是 0，看不出来，补角块顶点量涨得多，不值
    private static void drawHalo(VertexConsumer vc, Matrix4f m, float[] edges,
                                 float z, float[] col, float alpha) {
        if (alpha <= 0.004f) {
            return;
        }
        for (int i = 0; i + ShieldWardShape.EDGE_STRIDE <= edges.length; i += ShieldWardShape.EDGE_STRIDE) {
            float x0 = edges[i], y0 = edges[i + 1];
            float x1 = edges[i + 2], y1 = edges[i + 3];
            float nx = edges[i + 4] * HALO_WIDTH;
            float ny = edges[i + 5] * HALO_WIDTH;
            quad3(vc, m,
                    x0, y0, z, alpha,
                    x1, y1, z, alpha,
                    x1 + nx, y1 + ny, z, 0f,
                    x0 + nx, y0 + ny, z, 0f,
                    col);
        }
    }

    // 四条半线而不是两条整线：line 的不透明度只能给两端，整线做不出中间最亮。
    // 锚位烘焙时就选在轮廓内部够深的地方，闪点不会骑在边上。
    private static void drawSparks(VertexConsumer vc, Matrix4f m, ShieldWardShape.Baked shape,
                                   float z, float[] col, float maxAlpha, float time, int seedId) {
        if (maxAlpha <= 0.004f) {
            return;
        }
        int anchors = shape.anchorCount();
        if (anchors <= 0) {
            return;
        }
        for (int i = 0; i < SPARK_COUNT; i++) {
            float phase = hash01(seedId * 3 + i * 541) * TAU;
            float s = Mth.sin(time * SPARK_OMEGA + phase);
            if (s <= 0f) {
                continue;
            }
            float bright = pow6(s) * maxAlpha;
            if (bright <= 0.004f) {
                continue;
            }
            int pick = (int) (hash01(seedId * 7 + i * 131) * anchors);
            if (pick >= anchors) {
                pick = anchors - 1;
            }
            float cx = shape.sparkAnchors[pick * ShieldWardShape.ANCHOR_STRIDE];
            float cy = shape.sparkAnchors[pick * ShieldWardShape.ANCHOR_STRIDE + 1];

            line(vc, m, cx, cy, cx, cy + SPARK_ARM, z, SPARK_HALF, col, bright, 0f);
            line(vc, m, cx, cy, cx, cy - SPARK_ARM, z, SPARK_HALF, col, bright, 0f);
            line(vc, m, cx, cy, cx + SPARK_ARM, cy, z, SPARK_HALF, col, bright, 0f);
            line(vc, m, cx, cy, cx - SPARK_ARM, cy, z, SPARK_HALF, col, bright, 0f);
        }
    }

    private static float hash01(int n) {
        n = (n ^ 61) ^ (n >>> 16);
        n = n + (n << 3);
        n = n ^ (n >>> 4);
        n = n * 0x27D4EB2D;
        n = n ^ (n >>> 15);
        return (n & 0xFFFF) / 65536f;
    }

    // 条纹锐度和闪点明灭曲线都固定用它，改锐度要改这里
    private static float pow6(float x) {
        float x2 = x * x;
        float x4 = x2 * x2;
        return x4 * x2;
    }

    private static float glint(float x, float y, float time, float seed) {
        float p1 = (x * 0.7f + y) / GLINT_PERIOD - time * GLINT_SPEED + seed;
        float s1 = Math.abs(Mth.sin((float) Math.PI * p1));
        float p2 = (-x * 0.5f + y * 1.3f) / (GLINT_PERIOD * 1.7f) - time * GLINT_SPEED_2 + seed * 0.6f;
        float s2 = Math.abs(Mth.sin((float) Math.PI * p2));
        return Math.min(1f, pow6(s1) + GLINT_SECOND_WEIGHT * pow6(s2));
    }

    // 只有两个附魔都在时才随时间变色，单个附魔保持恒定色，好一眼认出是哪个。
    // 相位混入实体 id，免得一群人齐刷刷一起变色。
    private static float resolveBlend(boolean hasScholar, boolean hasImmutable,
                                      float time, int seedId) {
        if (!hasScholar) {
            return 1f;
        }
        if (!hasImmutable) {
            return 0f;
        }
        float t = 0.5f + 0.5f * Mth.sin(time * SWITCH_OMEGA + seedId * 0.41f);
        return t * t * (3f - 2f * t);
    }

    private static void mixPalette(float blend) {
        lerpColor(MIX_CORE, C_MANA_CORE, C_GOLD_CORE, blend);
        lerpColor(MIX_MAIN, C_MANA_MAIN, C_GOLD_MAIN, blend);
    }

    private static void lerpColor(float[] dst, float[] a, float[] b, float t) {
        dst[0] = a[0] + (b[0] - a[0]) * t;
        dst[1] = a[1] + (b[1] - a[1]) * t;
        dst[2] = a[2] + (b[2] - a[2]) * t;
    }

    // 只升不降：收起盾牌时 renderOnItem 根本不会被调用，没有时机驱动淡出，条目靠 onClientTick 按过期时间清。
    // 用墙钟差值不用 tick，TPS 波动时展开速度不变。
    private static float advanceState(int stateKey) {
        long now = System.currentTimeMillis();
        WardState st = STATE.get(stateKey);
        if (st == null) {
            st = new WardState();
            st.value = 0f;
            st.lastUpdate = now;
            STATE.put(stateKey, st);
        }
        float dt = (now - st.lastUpdate) / 1000f;
        if (dt < 0f) {
            dt = 0f;
        } else if (dt > MAX_STEP_SECONDS) {
            dt = MAX_STEP_SECONDS;
        }
        st.lastUpdate = now;

        if (st.value < 1f) {
            st.value = Math.min(1f, st.value + dt / APPEAR_SECONDS);
        }
        return st.value;
    }

    // 实体死亡、卸载、换下盾牌、走出 CULL_DISTANCE 之后都不再渲染，条目会一直留在表里，要靠这里按过期清
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().level == null) {
            STATE.clear();
            ShieldWardShape.clearCache();
            return;
        }
        if (STATE.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<Integer, WardState>> it = STATE.entrySet().iterator();
        while (it.hasNext()) {
            WardState st = it.next().getValue();
            if (now - st.lastUpdate > STATE_EXPIRY_MS) {
                it.remove();
            }
        }
    }

    // 注册表要等模组加载完才能用；解析到了才标记完成，免得把 null 固化下来
    @Nullable
    private static Enchantment resolveScholar() {
        if (!scholarResolved) {
            scholarCache = BuiltInRegistries.ENCHANTMENT.get(
                    new ResourceLocation(Reference.MOD_ID, SCHOLAR_SHIELD_ID));
            scholarResolved = (scholarCache != null);
        }
        return scholarCache;
    }

    @Nullable
    private static Enchantment resolveImmutable() {
        if (!immutableResolved) {
            immutableCache = BuiltInRegistries.ENCHANTMENT.get(
                    new ResourceLocation(Reference.MOD_ID, IMMUTABLE_SHIELD_ID));
            immutableResolved = (immutableCache != null);
        }
        return immutableCache;
    }

    // 坐标以物品几何中心为原点，1 单位 = 1 格，+Z 为正面（外侧）

    // 渲染类型开了 NO_CULL，缠绕方向无所谓
    private static void quad3(VertexConsumer vc, Matrix4f m,
                              float x1, float y1, float z1, float a1,
                              float x2, float y2, float z2, float a2,
                              float x3, float y3, float z3, float a3,
                              float x4, float y4, float z4, float a4,
                              float[] col) {
        if (a1 <= 0.004f && a2 <= 0.004f && a3 <= 0.004f && a4 <= 0.004f) {
            return;
        }
        float r = col[0], g = col[1], b = col[2];
        vc.vertex(m, x1, y1, z1).color(r, g, b, a1).endVertex();
        vc.vertex(m, x2, y2, z2).color(r, g, b, a2).endVertex();
        vc.vertex(m, x3, y3, z3).color(r, g, b, a3).endVertex();

        vc.vertex(m, x1, y1, z1).color(r, g, b, a1).endVertex();
        vc.vertex(m, x3, y3, z3).color(r, g, b, a3).endVertex();
        vc.vertex(m, x4, y4, z4).color(r, g, b, a4).endVertex();
    }

    private static void line(VertexConsumer vc, Matrix4f m,
                             float x1, float y1, float x2, float y2, float z,
                             float half, float[] col, float a1, float a2) {
        if (a1 <= 0.004f && a2 <= 0.004f) {
            return;
        }
        float dx = x2 - x1;
        float dy = y2 - y1;
        float len = Mth.sqrt(dx * dx + dy * dy);
        if (len < 1.0e-6f) {
            return;
        }
        float nx = -dy / len * half;
        float ny = dx / len * half;
        quad3(vc, m,
                x1 + nx, y1 + ny, z, a1,
                x2 + nx, y2 + ny, z, a2,
                x2 - nx, y2 - ny, z, a2,
                x1 - nx, y1 - ny, z, a1,
                col);
    }
}
