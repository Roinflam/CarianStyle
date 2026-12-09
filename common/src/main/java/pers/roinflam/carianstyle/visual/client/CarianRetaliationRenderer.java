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
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 画的是举着盾、还没反击的待命状态；打出去以后那三道剑由 GlintbladesEffectRenderer 接管。
// 不用网络包：isBlocking() 和 getUseItem() 都随实体同步，附魔在物品 NBT 里；用 getUseItem() 不遍历双手，另一只手碰巧也带这个附魔时不会误判。
// 效果类特效得走 ClientSyncEffectManager，是因为原版只在开始追踪实体时同步一次效果列表，附魔和举盾没这个问题。
// 举起靠原版 getTicksUsingItem() 驱动；放下时 isBlocking() 立刻变 false，所以用 FADE_STATE 记下最后的姿态原地淡出。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class CarianRetaliationRenderer {

    private static final String RETALIATION_ID = "carian_retaliation";

    // 不能大于 SharedEntityQuery.QUERY_RANGE，不然会漏实体
    private static final double CULL = 48.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);

    // 用差值再转 float：currentTimeMillis()/1000f 约 1.7e9，超出 float 精度，逐帧算出来一样，动画不动
    private static final long START_MILLIS = System.currentTimeMillis();

    // 6 tick 和原版盾牌举起的手感差不多
    private static final float APPEAR_TICKS = 6.0f;

    private static final float FADE_SECONDS = 0.28f;

    // 半径才 0.75 格左右，14 段偏离不到 2cm
    private static final int RING_SEGMENTS_MIN = 14;
    private static final float TICK_KEEP_THRESHOLD = 0.5f;
    private static final float INNER_RING_KEEP_THRESHOLD = 0.45f;
    private static final float BLADE_SPARK_KEEP_THRESHOLD = 0.4f;

    // 和 GlintbladesEffectRenderer 用同一组颜色，待命的和飞出去的是同一批剑，要改两边一起改
    private static final int GLINT_CORE = 0xEAF4FF;
    private static final int GLINT_BLUE = 0x8FD2FF;
    private static final int GLINT_DEEP = 0x3A6FC0;

    // C_ 开头的是类加载时解包好的常量，只读：Java 数组没法设成不可变，
    // 误当 VisualColor.*Into 的 dst 传进去，这个配色以后每帧都是错的
    private static final float[] C_GLINT_CORE = VisualColor.constant(GLINT_CORE);
    private static final float[] C_GLINT_BLUE = VisualColor.constant(GLINT_BLUE);
    private static final float[] C_GLINT_DEEP = VisualColor.constant(GLINT_DEEP);

    private static final double WARD_FORWARD = 0.72;
    private static final double WARD_HEIGHT = 1.15;
    private static final double WARD_RADIUS = 0.75;
    private static final double WARD_INNER_RATIO = 0.58;
    private static final double WARD_STAR_RATIO = 0.82;
    private static final int WARD_SEGMENTS = 24;
    private static final double WARD_RING_HALF = 0.022;
    private static final float WARD_ROT_SPEED = 0.75f;
    private static final float WARD_BREATH_SPEED = 1.6f;
    private static final float WARD_RING_ALPHA = 0.8f;
    private static final float WARD_INNER_ALPHA = 0.55f;
    private static final float WARD_STAR_ALPHA = 0.7f;
    private static final int WARD_TICK_COUNT = 12;
    private static final double WARD_TICK_LENGTH = 0.12;
    private static final float WARD_TICK_ALPHA = 0.45f;

    // 固定 3 把，和附魔实际生成的辉剑数一样；等级只影响伤害，不影响数量
    private static final int BLADE_COUNT = 3;
    private static final double BLADE_ORBIT_RATIO = 0.62;
    private static final double BLADE_LENGTH = 0.42;
    private static final double BLADE_HALF_WIDTH = 0.035;
    private static final float BLADE_ORBIT_SPEED = 1.15f;
    private static final float BLADE_BOB_SPEED = 2.3f;
    private static final double BLADE_BOB_AMOUNT = 0.05;
    private static final float BLADE_ALPHA = 0.9f;

    private static final float CORE_SIZE = 0.075f;
    private static final float CORE_ALPHA = 0.75f;

    // 注册表要等模组加载完才能查，所以懒解析，解析成功后就不变了
    private static Enchantment retaliationCache;
    private static boolean retaliationResolved;

    private static final Map<Integer, FadeState> FADE_STATE = new HashMap<>();

    // 记放盾那一刻的坐标和朝向，不跟着实体走：放下盾以后人冲出去或转身，阵跟着跑就像盾放下了阵还在追
    private static final class FadeState {
        float startTime;
        double x;
        double y;
        double z;
        float yawRad;
        // 刚举起就放下时法阵还没展开完，淡出要从当时的大小开始
        float appear;
    }

    private CarianRetaliationRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 开关要判断在实体查询和几何计算之前，放进循环里就只省掉了绘制
        if (!VisualToggle.isEnabled(VisualEffectType.CARIAN_RETALIATION)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        // 离开世界时要清掉，不然会留到下次进世界，和新的实体 id 撞号
        if (mc.level == null || mc.player == null) {
            FADE_STATE.clear();
            return;
        }
        BufferBuilder builder = VisualBatch.builder();
        if (builder == null) {
            return;
        }
        Enchantment retaliation = resolveRetaliation();
        if (retaliation == null) {
            // 附魔可能被 uninstallEnchantment 配置禁用了，没注册
            return;
        }
        Vec3 cam = VisualBatch.cameraPosition();
        if (cam == null) {
            return;
        }

        Matrix4f matrix = VisualBatch.matrix();
        float partial = VisualBatch.partialTick();
        float time = (System.currentTimeMillis() - START_MILLIS) / 1000f;

        List<LivingEntity> candidates = SharedEntityQuery.livingEntitiesNearCamera(mc, cam);

        Set<Integer> stillBlocking = new HashSet<>();

        for (LivingEntity entity : candidates) {
            if (!isRetaliationBlocking(entity, retaliation)) {
                continue;
            }

            double ex = Mth.lerp((double) partial, entity.xo, entity.getX());
            double ey = Mth.lerp((double) partial, entity.yo, entity.getY());
            double ez = Mth.lerp((double) partial, entity.zo, entity.getZ());

            float yawDeg = Mth.rotLerp(partial, entity.yRotO, entity.getYRot());
            float yawRad = yawDeg * ((float) Math.PI / 180f);

            // MC 里 yaw=0 面向 +Z，朝向单位向量是 (-sin, 0, cos)
            double fwdX = -Math.sin(yawRad);
            double fwdZ = Math.cos(yawRad);
            double wx = ex + fwdX * WARD_FORWARD;
            double wy = ey + WARD_HEIGHT;
            double wz = ez + fwdZ * WARD_FORWARD;

            double dx = wx - cam.x;
            double dy = wy - cam.y;
            double dz = wz - cam.z;
            double distSqr = dx * dx + dy * dy + dz * dz;
            if (distSqr > CULL_SQR) {
                continue;
            }

            float appear = easeOutCubic(Mth.clamp(
                    (entity.getTicksUsingItem() + partial) / APPEAR_TICKS, 0f, 1f));

            int id = entity.getId();
            stillBlocking.add(id);
            // 举着盾时每帧刷新姿态快照，放下那一帧留下的就是最后的姿态
            FadeState st = FADE_STATE.get(id);
            if (st == null) {
                st = new FadeState();
                FADE_STATE.put(id, st);
            }
            st.startTime = -1f;
            st.x = wx;
            st.y = wy;
            st.z = wz;
            st.yawRad = yawRad;
            st.appear = appear;

            float detail = VisualLod.detail(distSqr);
            VisualLod.countInstance();

            drawWard(builder, matrix,
                    (float) dx, (float) dy, (float) dz, yawRad, appear, 1f, time, id, detail);
        }

        Iterator<Map.Entry<Integer, FadeState>> it = FADE_STATE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, FadeState> e = it.next();
            int id = e.getKey();
            FadeState st = e.getValue();

            if (stillBlocking.contains(id)) {
                continue;
            }

            if (st.startTime < 0f) {
                st.startTime = time;
            }

            float t = (time - st.startTime) / FADE_SECONDS;
            if (t >= 1f) {
                it.remove();
                continue;
            }

            float v = 1f - t;
            float shrink = st.appear * (0.6f + 0.4f * v);

            double dx = st.x - cam.x;
            double dy = st.y - cam.y;
            double dz = st.z - cam.z;
            double distSqr = dx * dx + dy * dy + dz * dz;
            if (distSqr > CULL_SQR) {
                continue;
            }

            float detail = VisualLod.detail(distSqr);
            VisualLod.countInstance();

            drawWard(builder, matrix,
                    (float) dx, (float) dy, (float) dz, st.yawRad, shrink, v, time, id, detail);
        }
    }

    // isBlocking() 已经查过正在使用且动作是 BLOCK，不用再判是不是盾
    private static boolean isRetaliationBlocking(LivingEntity entity, Enchantment retaliation) {
        if (!entity.isBlocking()) {
            return false;
        }
        ItemStack shield = entity.getUseItem();
        if (shield.isEmpty() || !shield.isEnchanted()) {
            return false;
        }
        return EnchantmentHelper.getItemEnchantmentLevel(retaliation, shield) > 0;
    }

    // 解析到了才标记完成，注册表还没就绪时不能把 null 固化下来
    @Nullable
    private static Enchantment resolveRetaliation() {
        if (!retaliationResolved) {
            retaliationCache = BuiltInRegistries.ENCHANTMENT.get(
                    new ResourceLocation(Reference.MOD_ID, RETALIATION_ID));
            retaliationResolved = (retaliationCache != null);
        }
        return retaliationCache;
    }

    // 平面基 u 是世界上方，w = (-fwdZ, 0, fwdX) 是持有者正右方。
    // P = center + w·r·cos(a) + u·r·sin(a)，a=0 指右手边、90° 指正上方。
    private static void drawWard(BufferBuilder b, Matrix4f m,
                                 float cx, float cy, float cz, float yawRad,
                                 float scale, float alpha, float time, int seedId, float detail) {
        if (scale <= 0.02f || alpha <= 0.01f) {
            return;
        }

        float fwdX = -Mth.sin(yawRad);
        float fwdZ = Mth.cos(yawRad);
        float ux = 0f, uy = 1f, uz = 0f;
        float wx = -fwdZ, wy = 0f, wz = fwdX;

        drawWardCircle(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz,
                scale, alpha, time, seedId, detail);
        drawStandbyBlades(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz,
                fwdX, fwdZ, scale, alpha, time, seedId, detail);
        drawCore(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz, scale, alpha, time, seedId);
    }

    // 外环和六芒星不管细节多低都画全：一个是轮廓、一个是辨识核心，加起来才 180 顶点
    private static void drawWardCircle(BufferBuilder b, Matrix4f m,
                                       float cx, float cy, float cz,
                                       float ux, float uy, float uz,
                                       float wx, float wy, float wz,
                                       float scale, float alpha, float time, int seedId, float detail) {
        float rot = time * WARD_ROT_SPEED + seedId * 0.6f;
        float breath = 0.92f + 0.08f * Mth.sin(time * WARD_BREATH_SPEED + seedId * 0.4f);
        double radius = WARD_RADIUS * scale * breath;
        if (radius <= 0.02) {
            return;
        }
        double hw = WARD_RING_HALF * scale;
        int segments = VisualLod.scaleSegments(WARD_SEGMENTS, RING_SEGMENTS_MIN, detail);

        planeRing(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz,
                radius - hw, radius + hw, segments, rot, C_GLINT_BLUE, WARD_RING_ALPHA * alpha, WARD_RING_ALPHA * alpha);
        planeRing(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz,
                radius + hw, radius + hw + 0.08 * scale, segments, rot,
                C_GLINT_BLUE, WARD_RING_ALPHA * 0.35f * alpha, 0f);

        if (VisualLod.keepLayer(detail, INNER_RING_KEEP_THRESHOLD)) {
            double rInner = radius * WARD_INNER_RATIO;
            planeRing(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz,
                    rInner - hw * 0.8, rInner + hw * 0.8, segments, -rot * 1.3f,
                    C_GLINT_DEEP, WARD_INNER_ALPHA * alpha, WARD_INNER_ALPHA * alpha);
        }

        double rStar = radius * WARD_STAR_RATIO;
        double starHalf = hw * 0.85;
        for (int i = 0; i < 6; i++) {
            float a1 = rot + TAU * i / 6f;
            float a2 = rot + TAU * ((i + 2) % 6) / 6f;
            planeLine(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz,
                    rStar * Mth.cos(a1), rStar * Mth.sin(a1),
                    rStar * Mth.cos(a2), rStar * Mth.sin(a2),
                    starHalf, C_GLINT_CORE, WARD_STAR_ALPHA * alpha, WARD_STAR_ALPHA * alpha);
        }

        if (VisualLod.keepLayer(detail, TICK_KEEP_THRESHOLD)) {
            int drawn = VisualLod.scale(WARD_TICK_COUNT, detail);
            int step = Math.max(1, WARD_TICK_COUNT / drawn);
            double rStart = radius + hw + 0.03 * scale;
            double rEnd = rStart + WARD_TICK_LENGTH * scale;
            double tickHalf = hw * 0.7;
            for (int i = 0; i < WARD_TICK_COUNT; i += step) {
                // 角度按原始 WARD_TICK_COUNT 算，抽掉一部分以后留下的刻度方位不变
                float a = -rot * 0.6f + TAU * i / WARD_TICK_COUNT;
                float ca = Mth.cos(a);
                float sa = Mth.sin(a);
                planeLine(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz,
                        rStart * ca, rStart * sa, rEnd * ca, rEnd * sa,
                        tickHalf, C_GLINT_BLUE, WARD_TICK_ALPHA * alpha, 0f);
            }
        }
    }

    // 不参与数量削减：3 把才 72 顶点，是认出奉还的唯一依据，120° 均布，少一把就不对称
    private static void drawStandbyBlades(BufferBuilder b, Matrix4f m,
                                          float cx, float cy, float cz,
                                          float ux, float uy, float uz,
                                          float wx, float wy, float wz,
                                          float fwdX, float fwdZ,
                                          float scale, float alpha, float time, int seedId, float detail) {
        float orbit = time * BLADE_ORBIT_SPEED + seedId * 0.8f;
        double orbitRadius = WARD_RADIUS * WARD_STAR_RATIO * BLADE_ORBIT_RATIO * scale;
        double bladeLen = BLADE_LENGTH * scale;
        double bladeHalf = BLADE_HALF_WIDTH * scale;
        boolean drawSpark = VisualLod.keepLayer(detail, BLADE_SPARK_KEEP_THRESHOLD);

        for (int i = 0; i < BLADE_COUNT; i++) {
            float a = orbit + TAU * i / BLADE_COUNT;
            float ca = Mth.cos(a);
            float sa = Mth.sin(a);

            double bob = Mth.sin(time * BLADE_BOB_SPEED + i * 2.1f + seedId * 0.3f) * BLADE_BOB_AMOUNT * scale;
            double rInner = orbitRadius + bob;
            double rOuter = rInner + bladeLen;

            double p0u = rInner * ca, p0v = rInner * sa;
            double p1u = rOuter * ca, p1v = rOuter * sa;

            bladeQuad(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz, fwdX, fwdZ,
                    p0u, p0v, p1u, p1v, bladeHalf * 2.2, C_GLINT_BLUE,
                    0.28f * alpha, 0.05f * alpha);
            bladeQuad(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz, fwdX, fwdZ,
                    p0u, p0v, p1u, p1v, bladeHalf, C_GLINT_CORE,
                    BLADE_ALPHA * 0.45f * alpha, BLADE_ALPHA * alpha);

            if (drawSpark) {
                float tipX = cx + wx * (float) p1u + ux * (float) p1v;
                float tipY = cy + wy * (float) p1u + uy * (float) p1v;
                float tipZ = cz + wz * (float) p1u + uz * (float) p1v;
                float tw = 0.7f + 0.3f * Mth.sin(time * 5f + i * 1.7f);
                billboardDiamond(b, m, tipX, tipY, tipZ,
                        (float) (bladeHalf * 2.6 * tw), C_GLINT_CORE, 0.8f * alpha * tw);
            }
        }
    }

    private static void drawCore(BufferBuilder b, Matrix4f m,
                                 float cx, float cy, float cz,
                                 float ux, float uy, float uz,
                                 float wx, float wy, float wz,
                                 float scale, float alpha, float time, int seedId) {
        float pulse = 0.75f + 0.25f * Mth.sin(time * 3.2f + seedId * 0.5f);
        billboardDiamond(b, m, cx, cy, cz, CORE_SIZE * scale * pulse,
                C_GLINT_CORE, CORE_ALPHA * alpha * pulse);
    }

    private static void planeRing(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float ux, float uy, float uz,
                                  float wx, float wy, float wz,
                                  double rInner, double rOuter, int segments, float rot,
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

            float ox0 = cx + (wx * prevCos + ux * prevSin) * (float) rOuter;
            float oy0 = cy + (wy * prevCos + uy * prevSin) * (float) rOuter;
            float oz0 = cz + (wz * prevCos + uz * prevSin) * (float) rOuter;
            float ox1 = cx + (wx * ca + ux * sa) * (float) rOuter;
            float oy1 = cy + (wy * ca + uy * sa) * (float) rOuter;
            float oz1 = cz + (wz * ca + uz * sa) * (float) rOuter;
            float ix0 = cx + (wx * prevCos + ux * prevSin) * (float) rInner;
            float iy0 = cy + (wy * prevCos + uy * prevSin) * (float) rInner;
            float iz0 = cz + (wz * prevCos + uz * prevSin) * (float) rInner;
            float ix1 = cx + (wx * ca + ux * sa) * (float) rInner;
            float iy1 = cy + (wy * ca + uy * sa) * (float) rInner;
            float iz1 = cz + (wz * ca + uz * sa) * (float) rInner;

            b.vertex(m, ox0, oy0, oz0).color(r, g, bl, alphaOuter).endVertex();
            b.vertex(m, ox1, oy1, oz1).color(r, g, bl, alphaOuter).endVertex();
            b.vertex(m, ix1, iy1, iz1).color(r, g, bl, alphaInner).endVertex();

            b.vertex(m, ox0, oy0, oz0).color(r, g, bl, alphaOuter).endVertex();
            b.vertex(m, ix1, iy1, iz1).color(r, g, bl, alphaInner).endVertex();
            b.vertex(m, ix0, iy0, iz0).color(r, g, bl, alphaInner).endVertex();

            // 这两行不能漏，漏了整环会塌成一个扇形
            prevCos = ca;
            prevSin = sa;
        }
    }

    private static void planeLine(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float ux, float uy, float uz,
                                  float wx, float wy, float wz,
                                  double px1, double py1, double px2, double py2,
                                  double hw, float[] col, float a1, float a2) {
        double ddx = px2 - px1;
        double ddy = py2 - py1;
        double len = Math.sqrt(ddx * ddx + ddy * ddy);
        if (len < 1.0e-6) {
            return;
        }
        double nx = -ddy / len * hw;
        double ny = ddx / len * hw;

        float r = col[0], g = col[1], bl = col[2];
        double a1u = px1 + nx, a1w = py1 + ny;
        double a2u = px1 - nx, a2w = py1 - ny;
        double b1u = px2 + nx, b1w = py2 + ny;
        double b2u = px2 - nx, b2w = py2 - ny;

        float ax1 = cx + wx * (float) a1u + ux * (float) a1w;
        float ay1 = cy + wy * (float) a1u + uy * (float) a1w;
        float az1 = cz + wz * (float) a1u + uz * (float) a1w;
        float ax2 = cx + wx * (float) a2u + ux * (float) a2w;
        float ay2 = cy + wy * (float) a2u + uy * (float) a2w;
        float az2 = cz + wz * (float) a2u + uz * (float) a2w;
        float bx1 = cx + wx * (float) b1u + ux * (float) b1w;
        float by1 = cy + wy * (float) b1u + uy * (float) b1w;
        float bz1 = cz + wz * (float) b1u + uz * (float) b1w;
        float bx2 = cx + wx * (float) b2u + ux * (float) b2w;
        float by2 = cy + wy * (float) b2u + uy * (float) b2w;
        float bz2 = cz + wz * (float) b2u + uz * (float) b2w;

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx1, by1, bz1).color(r, g, bl, a2).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();
        b.vertex(m, ax2, ay2, az2).color(r, g, bl, a1).endVertex();
    }

    // 展开方向取法阵的平面基，不用世界 X/Z：法阵能朝任意水平方向，用世界轴在某些朝向下会退化成一条线
    private static void bladeQuad(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float ux, float uy, float uz,
                                  float wx, float wy, float wz,
                                  float fwdX, float fwdZ,
                                  double px1, double py1, double px2, double py2,
                                  double hw, float[] col, float a1, float a2) {
        if (a1 <= 0.002f && a2 <= 0.002f) {
            return;
        }
        planeLine(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz, px1, py1, px2, py2, hw, col, a1, a2);

        float r = col[0], g = col[1], bl = col[2];
        float sx1 = cx + wx * (float) px1 + ux * (float) py1;
        float sy1 = cy + wy * (float) px1 + uy * (float) py1;
        float sz1 = cz + wz * (float) px1 + uz * (float) py1;
        float sx2 = cx + wx * (float) px2 + ux * (float) py2;
        float sy2 = cy + wy * (float) px2 + uy * (float) py2;
        float sz2 = cz + wz * (float) px2 + uz * (float) py2;
        float ox = fwdX * (float) hw;
        float oz = fwdZ * (float) hw;

        b.vertex(m, sx1 - ox, sy1, sz1 - oz).color(r, g, bl, a1).endVertex();
        b.vertex(m, sx1 + ox, sy1, sz1 + oz).color(r, g, bl, a1).endVertex();
        b.vertex(m, sx2 + ox, sy2, sz2 + oz).color(r, g, bl, a2).endVertex();

        b.vertex(m, sx1 - ox, sy1, sz1 - oz).color(r, g, bl, a1).endVertex();
        b.vertex(m, sx2 + ox, sy2, sz2 + oz).color(r, g, bl, a2).endVertex();
        b.vertex(m, sx2 - ox, sy2, sz2 - oz).color(r, g, bl, a2).endVertex();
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
