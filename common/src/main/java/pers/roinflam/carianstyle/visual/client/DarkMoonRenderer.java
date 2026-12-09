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
import pers.roinflam.carianstyle.utils.util.DayNightUtil;

import javax.annotation.Nullable;
import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 不走网络包：夜晚用 DayNightUtil.isDay 现算，附魔在装备 NBT 里，观察者都读得到。
// 效果类的演出要走 ClientSyncEffectManager，是因为原版只在开始追踪时同步一次效果列表，附魔没这个问题。
// 月相靠球面着色的光源方向出来，不另画暗面。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class DarkMoonRenderer {

    private static final String DARK_MOON_ID = "dark_moon";
    private static final String FULL_MOON_ID = "full_moon";

    // 不能大于 SharedEntityQuery.QUERY_RANGE，否则会漏掉实体
    private static final double CULL = 48.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);
    private static final float PI = (float) Math.PI;
    private static final float Y_OFFSET = 0.02f;

    // 动画时间要用和它的差值再转 float：currentTimeMillis()/1000f 约 1.7e9，超出 float 精度，逐帧算出来都一样，动画就停了
    private static final long START_MILLIS = System.currentTimeMillis();

    // 月轮最显眼，多边形化最扎眼，下限给高些
    private static final int DISC_SEGMENTS_MIN = 14;
    private static final int POOL_SEGMENTS_MIN = 8;
    private static final int DUST_SEGMENTS_MIN = 4;
    private static final float TICK_KEEP_THRESHOLD = 0.5f;
    private static final float DUST_KEEP_THRESHOLD = 0.45f;

    private static final int MOON_CORE = 0xF0F6FF;
    private static final int MOON_GLOW = 0xA8C4F0;
    private static final int MOON_DEEP = 0x3F5C99;

    // C_ 开头的是类加载时解包好的常量数组，只读：误当 VisualColor.*Into 的 dst 传进去，配色就永久被改掉了
    private static final float[] C_MOON_CORE = VisualColor.constant(MOON_CORE);
    private static final float[] C_MOON_GLOW = VisualColor.constant(MOON_GLOW);
    private static final float[] C_MOON_DEEP = VisualColor.constant(MOON_DEEP);

    private static final float DISC_HEIGHT_FACTOR = 1.45f;
    private static final float DISC_RADIUS_FACTOR = 0.62f;
    private static final int DISC_SEGMENTS = 32;
    private static final float DISC_ROT_SPEED = 0.32f;
    private static final float DISC_BREATH_SPEED = 0.85f;
    private static final float DISC_FILL_ALPHA = 0.62f;

    private static final int SPHERE_RINGS = 6;
    // 再少会出现明显色带
    private static final int SPHERE_RINGS_MIN = 3;

    // 明显侧照，明暗界线落在球面偏右，看着是亏凸月；共鸣时换成近正照，接近满月
    private static final float LIGHT_U_GIBBOUS = 0.62f;
    private static final float LIGHT_W_GIBBOUS = 0.72f;
    private static final float LIGHT_U_RESONANCE = 0.20f;
    private static final float LIGHT_W_RESONANCE = 0.95f;
    private static final float LIGHT_V = 0.24f;
    // 不能是 0：暗侧纯黑，像挖了个洞
    private static final float MOON_AMBIENT = 0.34f;

    private static final float HALO_ALPHA = 0.34f;

    private static final int TICK_COUNT = 16;
    private static final double TICK_LENGTH_RATIO = 0.18;
    private static final double TICK_START_RATIO = 1.26;
    private static final float TICK_ALPHA = 0.45f;

    // 每 3 个一组：right、up、半径，都是相对月轮半径的比例。
    // 手调的，刻意大小不一、不对称，对称了像图案不像月面。
    private static final float[] MOON_MARIA = {
            -0.25f, 0.30f, 0.30f,
            0.28f, 0.12f, 0.22f,
            -0.05f, -0.28f, 0.26f,
            0.35f, -0.35f, 0.16f,
            -0.42f, -0.08f, 0.14f
    };

    private static final float MARIA_ALPHA = 0.34f;

    private static final float RESONANCE_SCALE = 1.35f;
    private static final float RESONANCE_ALPHA_MUL = 1.3f;
    private static final float RESONANCE_HALO_FACTOR = 1.28f;
    private static final double RESONANCE_HALO_HALF_RATIO = 0.14;
    private static final float RESONANCE_HALO_ALPHA = 0.32f;

    private static final int DUST_COUNT = 10;
    private static final int DUST_RESONANCE_EXTRA = 4;
    private static final float DUST_RISE_SPEED = 0.13f;
    private static final float DUST_RISE_HEIGHT_FACTOR = 1.25f;
    private static final float DUST_SPREAD_FACTOR = 0.55f;
    private static final float DUST_SIZE = 0.055f;
    private static final int DUST_SEGMENTS = 8;
    private static final float DUST_BASE_ALPHA = 0.7f;

    private static final int POOL_SEGMENTS = 24;
    private static final float POOL_RADIUS_FACTOR = 1.15f;
    private static final float POOL_ALPHA = 0.2f;
    private static final float POOL_BREATH_SPEED = 0.4f;

    private static Enchantment darkMoonCache;
    private static boolean darkMoonResolved;

    private static Enchantment fullMoonCache;
    private static boolean fullMoonResolved;

    private DarkMoonRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 开关判断放在实体查询之前：放进循环里只省得掉绘制，查询和遍历照样要付
        if (!VisualToggle.isEnabled(VisualEffectType.DARK_MOON)) {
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

        // 不能用 level.isDay()：客户端的 skyDarken 从进世界起就没更新过，永远是白天
        if (DayNightUtil.isDay(mc.level)) {
            return;
        }

        Enchantment darkMoon = resolveDarkMoon();
        if (darkMoon == null) {
            // 被 uninstallEnchantment 禁用时附魔不注册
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

        Enchantment fullMoon = resolveFullMoon();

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
            if (!hasDarkMoon(entity, darkMoon)) {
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
            // 少登记一个渲染器，全局 crowdFactor 就会被高估
            VisualLod.countInstance();

            boolean resonance = hasFullMoon(entity, fullMoon);

            float width = entity.getBbWidth();
            float height = entity.getBbHeight();

            float rx = (float) dx;
            float ryFoot = (float) dy;
            float rz = (float) dz;

            drawMoonPool(builder, matrix, rx, ryFoot + Y_OFFSET, rz, width, time, entity.getId(),
                    resonance, detail);
            if (VisualLod.keepLayer(detail, DUST_KEEP_THRESHOLD)) {
                drawMoonDust(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(),
                        resonance, rightX, rightY, rightZ, upX, upY, upZ, detail);
            }
            drawMoonDisc(builder, matrix, rx, ryFoot, rz, width, height, time, entity.getId(),
                    resonance, rightX, rightY, rightZ, upX, upY, upZ, detail);
        }
    }

    // 先用 isEnchanted 过滤：它只看有没有附魔标签，大多数实体空手或拿着没附魔的东西，
    // 能省掉绝大部分 getItemEnchantmentLevel 的遍历和解析
    private static boolean hasDarkMoon(LivingEntity entity, Enchantment darkMoon) {
        ItemStack main = entity.getMainHandItem();
        if (main.isEmpty() || !main.isEnchanted()) {
            return false;
        }
        return EnchantmentHelper.getItemEnchantmentLevel(darkMoon, main) > 0;
    }

    // 只看护甲槽，和 EnchantmentDarkMoon.hasFullMoonEnchantment 保持一致
    private static boolean hasFullMoon(LivingEntity entity, @Nullable Enchantment fullMoon) {
        if (fullMoon == null) {
            return false;
        }
        for (ItemStack armor : entity.getArmorSlots()) {
            if (armor.isEmpty() || !armor.isEnchanted()) {
                continue;
            }
            if (EnchantmentHelper.getItemEnchantmentLevel(fullMoon, armor) > 0) {
                return true;
            }
        }
        return false;
    }

    // 注册表要等模组加载完才查得到；解析成功才算数，否则注册表没就绪时会把 null 固定下来
    @Nullable
    private static Enchantment resolveDarkMoon() {
        if (!darkMoonResolved) {
            darkMoonCache = BuiltInRegistries.ENCHANTMENT.get(
                    new ResourceLocation(Reference.MOD_ID, DARK_MOON_ID));
            darkMoonResolved = (darkMoonCache != null);
        }
        return darkMoonCache;
    }

    @Nullable
    private static Enchantment resolveFullMoon() {
        if (!fullMoonResolved) {
            fullMoonCache = BuiltInRegistries.ENCHANTMENT.get(
                    new ResourceLocation(Reference.MOD_ID, FULL_MOON_ID));
            fullMoonResolved = (fullMoonCache != null);
        }
        return fullMoonCache;
    }

    // 月海和明暗不跟外缘刻度一起转：月球潮汐锁定，月面朝向不变。
    // 盘面和外环细节再低也画全，能削的只有分段数、刻度和月海。
    private static void drawMoonDisc(BufferBuilder b, Matrix4f m,
                                     float cx, float cyFoot, float cz,
                                     float width, float height,
                                     float time, int seedId, boolean resonance,
                                     float rgX, float rgY, float rgZ,
                                     float upX, float upY, float upZ, float detail) {
        float rot = time * DISC_ROT_SPEED + seedId * 0.6f;
        float breath = 0.92f + 0.08f * Mth.sin(time * DISC_BREATH_SPEED + seedId * 0.4f);
        float bob = Mth.sin(time * 0.45f + seedId * 0.3f) * 0.07f;

        float scale = resonance ? RESONANCE_SCALE : 1f;
        float alphaMul = resonance ? RESONANCE_ALPHA_MUL : 1f;
        double radius = width * DISC_RADIUS_FACTOR * scale * breath;
        if (radius <= 0.02) {
            return;
        }
        float discY = cyFoot + height * DISC_HEIGHT_FACTOR + bob;

        int segments = VisualLod.scaleSegments(DISC_SEGMENTS, DISC_SEGMENTS_MIN, detail);

        int rings = VisualLod.scaleSegments(SPHERE_RINGS, SPHERE_RINGS_MIN, detail);
        float lu = resonance ? LIGHT_U_RESONANCE : LIGHT_U_GIBBOUS;
        float lw = resonance ? LIGHT_W_RESONANCE : LIGHT_W_GIBBOUS;
        bbSphere(b, m, cx, discY, cz, radius, rings, segments,
                rgX, rgY, rgZ, upX, upY, upZ, C_MOON_CORE,
                lu, LIGHT_V, lw, MOON_AMBIENT,
                clamp01(DISC_FILL_ALPHA * alphaMul * breath));

        int mariaSegs = Math.max(6, segments / 3);
        int mariaCount = MOON_MARIA.length / 3;
        int mariaDrawn = VisualLod.scale(mariaCount, detail);
        int mariaStep = Math.max(1, mariaCount / mariaDrawn);
        for (int i = 0; i < mariaCount; i += mariaStep) {
            double mu = MOON_MARIA[i * 3] * radius;
            double mv = MOON_MARIA[i * 3 + 1] * radius;
            double mr = MOON_MARIA[i * 3 + 2] * radius;
            // 和球体用同一光源，暗侧的月海才会融进阴影
            float nu = MOON_MARIA[i * 3];
            float nv = MOON_MARIA[i * 3 + 1];
            float shade = sphereShade(nu, nv, lu, LIGHT_V, lw, MOON_AMBIENT);
            float edgeSquash = Mth.sqrt(Math.max(0f, 1f - nu * nu - nv * nv));
            float mx = cx + rgX * (float) mu + upX * (float) mv;
            float my = discY + rgY * (float) mu + upY * (float) mv;
            float mz = cz + rgZ * (float) mu + upZ * (float) mv;
            bbDisc(b, m, mx, my, mz, mr * (0.55 + 0.45 * edgeSquash), mariaSegs,
                    rgX, rgY, rgZ, upX, upY, upZ,
                    C_MOON_DEEP, MARIA_ALPHA * shade * breath, 0f);
        }

        // 不画硬轮廓线，会把球压回成一枚有边的硬币
        bbRing(b, m, cx, discY, cz, radius, radius * 1.22, segments, 0f,
                rgX, rgY, rgZ, upX, upY, upZ, C_MOON_GLOW,
                clamp01(HALO_ALPHA * alphaMul * breath), 0f);

        if (resonance) {
            double haloR = radius * RESONANCE_HALO_FACTOR;
            double haloHalf = radius * RESONANCE_HALO_HALF_RATIO;
            bbRing(b, m, cx, discY, cz, haloR - haloHalf, haloR + haloHalf, segments, 0f,
                    rgX, rgY, rgZ, upX, upY, upZ, C_MOON_GLOW,
                    RESONANCE_HALO_ALPHA * breath, RESONANCE_HALO_ALPHA * breath);
        }

        // 按步长抽，不能截断，截断就只剩一段圆弧
        if (VisualLod.keepLayer(detail, TICK_KEEP_THRESHOLD)) {
            int drawn = VisualLod.scale(TICK_COUNT, detail);
            int step = Math.max(1, TICK_COUNT / drawn);
            double rStart = radius * TICK_START_RATIO;
            double rEnd = rStart + radius * TICK_LENGTH_RATIO;
            double tickHalf = radius * 0.03;
            for (int i = 0; i < TICK_COUNT; i += step) {
                // 角度基准用原始 TICK_COUNT，保证保留刻度的方位与全细节时一致
                float a = rot + TAU * i / TICK_COUNT;
                float ca = Mth.cos(a);
                float sa = Mth.sin(a);
                bbLine(b, m, cx, discY, cz, rgX, rgY, rgZ, upX, upY, upZ,
                        rStart * ca, rStart * sa, rEnd * ca, rEnd * sa,
                        tickHalf, C_MOON_GLOW, TICK_ALPHA * alphaMul * breath, 0f);
            }
        }
    }

    // 位置由 seedFor(entityId, i) 定、角度和下标无关，按细节截断时留下的轨迹不变，
    // 靠近时是慢慢多出几粒，不会重新洗牌
    private static void drawMoonDust(BufferBuilder b, Matrix4f m,
                                     float cx, float cyFoot, float cz,
                                     float width, float height,
                                     float time, int seedId, boolean resonance,
                                     float rightX, float rightY, float rightZ,
                                     float upX, float upY, float upZ, float detail) {
        int baseCount = DUST_COUNT + (resonance ? DUST_RESONANCE_EXTRA : 0);
        int count = VisualLod.scale(baseCount, detail);
        int segments = VisualLod.scaleSegments(DUST_SEGMENTS, DUST_SEGMENTS_MIN, detail);
        float alphaMul = resonance ? RESONANCE_ALPHA_MUL : 1f;
        float riseHeight = height * DUST_RISE_HEIGHT_FACTOR;
        float spread = width * DUST_SPREAD_FACTOR;

        for (int i = 0; i < count; i++) {
            long s = seedFor(seedId, i + 300);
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
            float swirl = (rngFloat(s) - 0.5f) * 1.2f;

            float t = frac(time * DUST_RISE_SPEED + phase);

            float env;
            if (t < 0.15f) {
                env = t / 0.15f;
            } else if (t > 0.6f) {
                env = 1f - (t - 0.6f) / 0.4f;
            } else {
                env = 1f;
            }
            if (env <= 0f) {
                continue;
            }

            float twinkle = 0.75f + 0.25f * Mth.sin(time * 1.8f + twPhase);
            float alpha = clamp01(DUST_BASE_ALPHA * env * twinkle * alphaMul);
            if (alpha <= 0.01f) {
                continue;
            }

            float curRad = spread * radFactor * (0.5f + 0.5f * t);
            float a = ang + t * swirl;
            float px = cx + (float) Math.cos(a) * curRad;
            float pz = cz + (float) Math.sin(a) * curRad;
            float py = cyFoot + t * riseHeight + Y_OFFSET;

            float[] col = (t < 0.5f) ? C_MOON_GLOW : C_MOON_CORE;
            float size = DUST_SIZE * sizeRand * (1.1f - 0.3f * t);

            emitSoftMote(b, m, px, py, pz, size, col[0], col[1], col[2], alpha,
                    rightX, rightY, rightZ, upX, upY, upZ, segments);
        }
    }

    // 贴地画，不做 billboard：这是洒在地上的月光
    private static void drawMoonPool(BufferBuilder b, Matrix4f m,
                                     float cx, float cy, float cz, float width,
                                     float time, int seedId, boolean resonance, float detail) {
        float breath = 0.9f + 0.1f * Mth.sin(time * POOL_BREATH_SPEED + seedId * 0.5f);
        float scale = resonance ? RESONANCE_SCALE : 1f;
        float alphaMul = resonance ? RESONANCE_ALPHA_MUL : 1f;
        float radius = width * POOL_RADIUS_FACTOR * scale * breath;
        int segments = VisualLod.scaleSegments(POOL_SEGMENTS, POOL_SEGMENTS_MIN, detail);

        drawHorizontalDisc(b, m, cx, cy, cz, radius, segments,
                C_MOON_GLOW[0], C_MOON_GLOW[1], C_MOON_GLOW[2],
                clamp01(POOL_ALPHA * alphaMul * breath));
    }

    // 单位圆内 (u, v) 的球面法线取 (u, v, sqrt(1 - u² - v²))，和光源点乘做逐顶点兰伯特着色，POSITION_COLOR 下也有球感。
    // 月相就是光源方向：L = (0,0,1) 正照是满月，越偏侧明暗界线越往中间推。
    private static void bbSphere(BufferBuilder b, Matrix4f m,
                                 float cx, float cy, float cz, double radius,
                                 int rings, int segments,
                                 float rgX, float rgY, float rgZ, float upX, float upY, float upZ,
                                 float[] col, float lu, float lv, float lw,
                                 float ambient, float alpha) {
        if (alpha <= 0.004f || radius <= 1.0e-4 || rings < 1 || segments < 3) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float rad = (float) radius;

        for (int i = 0; i < rings; i++) {
            float t0 = (float) i / rings;
            float t1 = (float) (i + 1) / rings;
            for (int j = 0; j < segments; j++) {
                float a0 = TAU * j / segments;
                float a1 = TAU * (j + 1) / segments;
                float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

                float u00 = t0 * c0, v00 = t0 * s0;
                float u01 = t0 * c1, v01 = t0 * s1;
                float u11 = t1 * c1, v11 = t1 * s1;
                float u10 = t1 * c0, v10 = t1 * s0;

                float sh00 = sphereShade(u00, v00, lu, lv, lw, ambient);
                float sh01 = sphereShade(u01, v01, lu, lv, lw, ambient);
                float sh11 = sphereShade(u11, v11, lu, lv, lw, ambient);
                float sh10 = sphereShade(u10, v10, lu, lv, lw, ambient);

                float x00 = cx + rgX * (u00 * rad) + upX * (v00 * rad);
                float y00 = cy + rgY * (u00 * rad) + upY * (v00 * rad);
                float z00 = cz + rgZ * (u00 * rad) + upZ * (v00 * rad);
                float x01 = cx + rgX * (u01 * rad) + upX * (v01 * rad);
                float y01 = cy + rgY * (u01 * rad) + upY * (v01 * rad);
                float z01 = cz + rgZ * (u01 * rad) + upZ * (v01 * rad);
                float x11 = cx + rgX * (u11 * rad) + upX * (v11 * rad);
                float y11 = cy + rgY * (u11 * rad) + upY * (v11 * rad);
                float z11 = cz + rgZ * (u11 * rad) + upZ * (v11 * rad);
                float x10 = cx + rgX * (u10 * rad) + upX * (v10 * rad);
                float y10 = cy + rgY * (u10 * rad) + upY * (v10 * rad);
                float z10 = cz + rgZ * (u10 * rad) + upZ * (v10 * rad);

                float aIn = alpha;
                float aOut = (i == rings - 1) ? alpha * 0.82f : alpha;

                b.vertex(m, x00, y00, z00).color(r * sh00, g * sh00, bl * sh00, aIn).endVertex();
                b.vertex(m, x01, y01, z01).color(r * sh01, g * sh01, bl * sh01, aIn).endVertex();
                b.vertex(m, x11, y11, z11).color(r * sh11, g * sh11, bl * sh11, aOut).endVertex();

                b.vertex(m, x00, y00, z00).color(r * sh00, g * sh00, bl * sh00, aIn).endVertex();
                b.vertex(m, x11, y11, z11).color(r * sh11, g * sh11, bl * sh11, aOut).endVertex();
                b.vertex(m, x10, y10, z10).color(r * sh10, g * sh10, bl * sh10, aOut).endVertex();
            }
        }
    }

    private static float sphereShade(float u, float v, float lu, float lv, float lw, float ambient) {
        float nzSq = 1f - u * u - v * v;
        float nz = (nzSq <= 0f) ? 0f : Mth.sqrt(nzSq);
        float lam = u * lu + v * lv + nz * lw;
        if (lam < 0f) {
            lam = 0f;
        }
        return ambient + (1f - ambient) * lam;
    }

    private static void bbDisc(BufferBuilder b, Matrix4f m,
                               float cx, float cy, float cz, double radius, int segments,
                               float rgX, float rgY, float rgZ, float upX, float upY, float upZ,
                               float[] col, float centerAlpha, float edgeAlpha) {
        if (centerAlpha <= 0.004f && edgeAlpha <= 0.004f) {
            return;
        }
        if (radius <= 1.0e-4) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float rad = (float) radius;
        float pex = 0f, pey = 0f, pez = 0f;
        for (int i = 0; i <= segments; i++) {
            float ang = TAU * i / segments;
            float ca = Mth.cos(ang) * rad;
            float sa = Mth.sin(ang) * rad;
            float ex = cx + rgX * ca + upX * sa;
            float ey = cy + rgY * ca + upY * sa;
            float ez = cz + rgZ * ca + upZ * sa;
            if (i > 0) {
                b.vertex(m, cx, cy, cz).color(r, g, bl, centerAlpha).endVertex();
                b.vertex(m, pex, pey, pez).color(r, g, bl, edgeAlpha).endVertex();
                b.vertex(m, ex, ey, ez).color(r, g, bl, edgeAlpha).endVertex();
            }
            pex = ex;
            pey = ey;
            pez = ez;
        }
    }

    private static void bbRing(BufferBuilder b, Matrix4f m,
                               float cx, float cy, float cz,
                               double rInner, double rOuter, int segments, float rot,
                               float rgX, float rgY, float rgZ, float upX, float upY, float upZ,
                               float[] col, float alphaInner, float alphaOuter) {
        if (rOuter <= rInner || segments < 3) {
            return;
        }
        if (alphaInner <= 0.004f && alphaOuter <= 0.004f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float ri = (float) rInner, ro = (float) rOuter;
        float prevCos = Mth.cos(rot);
        float prevSin = Mth.sin(rot);
        for (int i = 1; i <= segments; i++) {
            float a = rot + TAU * i / segments;
            float ca = Mth.cos(a);
            float sa = Mth.sin(a);

            float ox0 = cx + (rgX * prevCos + upX * prevSin) * ro;
            float oy0 = cy + (rgY * prevCos + upY * prevSin) * ro;
            float oz0 = cz + (rgZ * prevCos + upZ * prevSin) * ro;
            float ox1 = cx + (rgX * ca + upX * sa) * ro;
            float oy1 = cy + (rgY * ca + upY * sa) * ro;
            float oz1 = cz + (rgZ * ca + upZ * sa) * ro;
            float ix0 = cx + (rgX * prevCos + upX * prevSin) * ri;
            float iy0 = cy + (rgY * prevCos + upY * prevSin) * ri;
            float iz0 = cz + (rgZ * prevCos + upZ * prevSin) * ri;
            float ix1 = cx + (rgX * ca + upX * sa) * ri;
            float iy1 = cy + (rgY * ca + upY * sa) * ri;
            float iz1 = cz + (rgZ * ca + upZ * sa) * ri;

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

    private static void bbLine(BufferBuilder b, Matrix4f m,
                               float cx, float cy, float cz,
                               float rgX, float rgY, float rgZ, float upX, float upY, float upZ,
                               double px1, double py1, double px2, double py2,
                               double hw, float[] col, float a1, float a2) {
        if (a1 <= 0.004f && a2 <= 0.004f) {
            return;
        }
        double ddx = px2 - px1;
        double ddy = py2 - py1;
        double len = Math.sqrt(ddx * ddx + ddy * ddy);
        if (len < 1.0e-6) {
            return;
        }
        double nx = -ddy / len * hw;
        double ny = ddx / len * hw;

        float r = col[0], g = col[1], bl = col[2];

        float a1u = (float) (px1 + nx), a1w = (float) (py1 + ny);
        float a2u = (float) (px1 - nx), a2w = (float) (py1 - ny);
        float b1u = (float) (px2 + nx), b1w = (float) (py2 + ny);
        float b2u = (float) (px2 - nx), b2w = (float) (py2 - ny);

        float ax1 = cx + rgX * a1u + upX * a1w;
        float ay1 = cy + rgY * a1u + upY * a1w;
        float az1 = cz + rgZ * a1u + upZ * a1w;
        float ax2 = cx + rgX * a2u + upX * a2w;
        float ay2 = cy + rgY * a2u + upY * a2w;
        float az2 = cz + rgZ * a2u + upZ * a2w;
        float bx1 = cx + rgX * b1u + upX * b1w;
        float by1 = cy + rgY * b1u + upY * b1w;
        float bz1 = cz + rgZ * b1u + upZ * b1w;
        float bx2 = cx + rgX * b2u + upX * b2w;
        float by2 = cy + rgY * b2u + upY * b2w;
        float bz2 = cz + rgZ * b2u + upZ * b2w;

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx1, by1, bz1).color(r, g, bl, a2).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();
        b.vertex(m, ax2, ay2, az2).color(r, g, bl, a1).endVertex();
    }


    private static void drawHorizontalDisc(BufferBuilder b, Matrix4f m,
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

    private static float clamp01(float v) {
        if (v < 0f) {
            return 0f;
        }
        return Math.min(v, 1f);
    }
}
