package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.client.RenderLevelStageEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import org.joml.Matrix4f;
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;
import pers.roinflam.carianstyle.network.ScarletRotSyncHandler;
import pers.roinflam.carianstyle.utils.Reference;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import javax.annotation.Nullable;
import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 判定三条取并集：原版只在开始追踪实体时同步一次效果，之后的变化不再发给观察者，hasEffect 只管玩家自己和追踪前就带着腐败的；
// 战斗中挂上的靠 ClientSyncEffectManager（ScarletRotSyncHandler 的序列号）；主手带腐败女神的必带腐败，附魔随物品 NBT 同步，同步链路坏了也不至于全黑。
// 客户端拿不到别的实体的效果等级和剩余时间，普通红雾统一按 0 级画、不做到期淡出。
// 感染源孢子按下标由内往外排，LOD 只能按步长抽、不能截断，截断后外圈全空，大光环塌成中心一小撮。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class ScarletRotMistRenderer {

    private static final String AEONIA_ENCHANT_ID = "aeonia";

    // 不能大于 SharedEntityQuery.QUERY_RANGE，不然会漏实体
    private static final double CULL = 48.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);
    private static final float Y_OFFSET = 0.02f;
    private static final int SPORE_SEGMENTS = 10;
    // 用差值再转 float：currentTimeMillis()/1000f 约 1.7e9，超出 float 精度，逐帧算出来一样，动画不动
    private static final long START_MILLIS = System.currentTimeMillis();

    private static final int SPORE_SEGMENTS_MIN = 4;
    private static final int DISC_SEGMENTS_MIN = 8;
    private static final float GROUND_OUTER_KEEP_THRESHOLD = 0.55f;
    private static final float AEONIA_OUTER_KEEP_THRESHOLD = 0.6f;

    private static final int SCARLET = 0xE0244A;
    private static final int SCARLET_DEEP = 0x800018;
    private static final int SCARLET_HAZE = 0x5A0012;

    private static final int BASE_SPORES = 16;
    // 客户端拿不到等级，现在统一按 0 级画，这项不生效
    private static final int SPORES_PER_LEVEL = 4;
    private static final int MAX_SPORES = 32;
    private static final float RISE_SPEED = 0.22f;
    private static final float SPORE_SIZE = 0.13f;
    private static final float RISE_HEIGHT_FACTOR = 1.5f;
    private static final float SPREAD_FACTOR = 1.0f;
    private static final float SPORE_BASE_ALPHA = 0.6f;

    private static final int GROUND_LAYERS = 2;
    private static final int GROUND_SEGMENTS = 24;
    private static final float GROUND_RADIUS_BASE = 1.6f;
    private static final float GROUND_RADIUS_STEP = 0.7f;
    private static final float GROUND_BASE_ALPHA = 0.26f;

    // 比附魔实际的 32 格小得多，只为观感，画满 32 格会糊满屏幕
    private static final float AEONIA_FIELD_RADIUS = 7.0f;
    private static final int AEONIA_GROUND_LAYERS = 3;
    private static final int AEONIA_GROUND_SEGMENTS = 32;
    private static final float AEONIA_GROUND_ALPHA = 0.15f;
    private static final int AEONIA_FIELD_SPORES = 32;
    private static final float AEONIA_RISE_SPEED = 0.16f;
    private static final float AEONIA_SPORE_HEIGHT = 2.6f;
    private static final float AEONIA_SPORE_SIZE = 0.13f;
    private static final float AEONIA_SPORE_ALPHA = 0.58f;
    private static final float AEONIA_SWIRL = 0.6f;
    // 默认 0 不画：脚下规律旋转的一圈光点容易被看成一圈红点；要开就设成 12 之类
    private static final int AEONIA_CORE_RING_COUNT = 0;
    private static final float AEONIA_CORE_RING_RADIUS = 1.2f;
    private static final float AEONIA_CORE_RING_SPEED = 0.3f;
    private static final float AEONIA_CORE_RING_HEIGHT = 0.15f;
    private static final float AEONIA_CORE_RING_SIZE = 0.14f;

    // 注册表要等模组加载完才能用，第一次用到时再解析，没解析到下次再试
    private static Enchantment aeoniaCache;
    private static boolean aeoniaResolved;

    private ScarletRotMistRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 放在任何实体查询和几何计算之前，放进循环里就只省掉了绘制
        if (!VisualToggle.isEnabled(VisualEffectType.SCARLET_ROT)) {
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

        final MobEffect rot = CarianStylePotion.SCARLET_ROT.get();
        final Enchantment aeonia = resolveAeonia();

        Matrix4f matrix = VisualBatch.matrix();
        float rightX = VisualBatch.rightX();
        float rightY = VisualBatch.rightY();
        float rightZ = VisualBatch.rightZ();
        float upX = VisualBatch.upX();
        float upY = VisualBatch.upY();
        float upZ = VisualBatch.upZ();

        float partial = VisualBatch.partialTick();
        // 用墙钟不用游戏刻：服务端卡顿时孢子照样平滑地飘
        float time = (System.currentTimeMillis() - START_MILLIS) / 1000f;

        for (LivingEntity entity : candidates) {
            if (!shouldRenderRot(entity, rot, aeonia)) {
                continue;
            }

            double ex = Mth.lerp((double) partial, entity.xo, entity.getX());
            double ey = Mth.lerp((double) partial, entity.yo, entity.getY());
            double ez = Mth.lerp((double) partial, entity.zo, entity.getZ());

            // 共享查询取的是方盒，角上会超出裁剪距离，这里按球形距离再剔一次
            double dx = ex - cam.x;
            double dy = ey - cam.y;
            double dz = ez - cam.z;
            double distSqr = dx * dx + dy * dy + dz * dz;
            if (distSqr > CULL_SQR) {
                continue;
            }

            float detail = VisualLod.detail(distSqr);
            VisualLod.countInstance();

            boolean isAeonia = hasAeonia(entity, aeonia);

            float width = entity.getBbWidth();
            float height = entity.getBbHeight();

            float rx = (float) dx;
            float ryGround = (float) dy + Y_OFFSET;
            float rz = (float) dz;

            drawGroundHaze(builder, matrix, rx, ryGround, rz, width, time, 0, 1f, entity.getId(), detail);
            drawRisingSpores(builder, matrix, rx, (float) dy, rz, width, height, time, 0, 1f,
                    entity.getId(), rightX, rightY, rightZ, upX, upY, upZ, detail);

            if (isAeonia) {
                drawAeoniaInfectionField(builder, matrix, rx, (float) dy, rz, time, 1f, entity.getId(),
                        rightX, rightY, rightZ, upX, upY, upZ, detail);
            }
        }
    }

    private static boolean shouldRenderRot(LivingEntity entity,
                                           @Nullable MobEffect rot,
                                           @Nullable Enchantment aeonia) {
        if (rot != null && entity.hasEffect(rot)) {
            return true;
        }
        if (ClientSyncEffectManager.shouldRenderEffect(
                ScarletRotSyncHandler.SCARLET_ROT_SERIAL, entity.getId())) {
            return true;
        }
        return hasAeonia(entity, aeonia);
    }

    private static boolean hasAeonia(LivingEntity entity, @Nullable Enchantment aeonia) {
        if (aeonia == null) {
            return false;
        }
        ItemStack main = entity.getMainHandItem();
        return !main.isEmpty() && EnchantmentHelper.getItemEnchantmentLevel(aeonia, main) > 0;
    }

    @Nullable
    private static Enchantment resolveAeonia() {
        if (!aeoniaResolved) {
            aeoniaCache = BuiltInRegistries.ENCHANTMENT.get(
                    new ResourceLocation(Reference.MOD_ID, AEONIA_ENCHANT_ID));
            aeoniaResolved = (aeoniaCache != null);
        }
        return aeoniaCache;
    }

    private static void drawGroundHaze(BufferBuilder b, Matrix4f m,
                                       float cx, float cy, float cz, float width,
                                       float time, int amplifier, float fade, int seedId, float detail) {
        float ampBoost = Math.min(0.10f, amplifier * 0.02f);
        float breath = 0.9f + 0.1f * Mth.sin(time * 1.5f + seedId * 0.7f);
        int col = lerpRgb(SCARLET_HAZE, SCARLET_DEEP, 0.5f + 0.5f * Mth.sin(time * 0.8f + seedId));
        float cr = ((col >> 16) & 0xFF) / 255f;
        float cg = ((col >> 8) & 0xFF) / 255f;
        float cb = (col & 0xFF) / 255f;

        int segments = VisualLod.scaleSegments(GROUND_SEGMENTS, DISC_SEGMENTS_MIN, detail);
        int layers = VisualLod.keepLayer(detail, GROUND_OUTER_KEEP_THRESHOLD) ? GROUND_LAYERS : 1;

        for (int layer = 0; layer < layers; layer++) {
            float radius = width * (GROUND_RADIUS_BASE + layer * GROUND_RADIUS_STEP) * breath;
            float centerAlpha = (GROUND_BASE_ALPHA + ampBoost - layer * 0.06f) * fade;
            if (centerAlpha <= 0f || radius <= 0.05f) {
                continue;
            }
            drawDisc(b, m, cx, cy, cz, radius, segments, cr, cg, cb, centerAlpha);
        }
    }

    private static void drawRisingSpores(BufferBuilder b, Matrix4f m,
                                         float cx, float cyFoot, float cz, float width, float height,
                                         float time, int amplifier, float fade, int seedId,
                                         float rightX, float rightY, float rightZ,
                                         float upX, float upY, float upZ, float detail) {
        int baseCount = Math.min(MAX_SPORES, BASE_SPORES + amplifier * SPORES_PER_LEVEL);
        int count = VisualLod.scale(baseCount, detail);
        int segments = VisualLod.scaleSegments(SPORE_SEGMENTS, SPORE_SEGMENTS_MIN, detail);
        float riseHeight = height * RISE_HEIGHT_FACTOR;
        float spread = width * SPREAD_FACTOR;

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
            float swirl = (rngFloat(s) - 0.5f) * 2.0f;

            float t = frac(time * RISE_SPEED + phase);

            float env;
            if (t < 0.15f) {
                env = t / 0.15f;
            } else if (t > 0.55f) {
                env = 1f - (t - 0.55f) / 0.45f;
            } else {
                env = 1f;
            }
            if (env <= 0f) {
                continue;
            }
            float twinkle = 0.7f + 0.3f * Mth.sin(time * 3f + twPhase);
            float alpha = SPORE_BASE_ALPHA * env * twinkle * fade;
            if (alpha <= 0.01f) {
                continue;
            }

            float curRad = spread * radFactor * (0.6f + 0.4f * t);
            float a = ang + t * swirl;
            float px = cx + (float) Math.cos(a) * curRad;
            float pz = cz + (float) Math.sin(a) * curRad;
            float py = cyFoot + t * riseHeight + Y_OFFSET;

            int col = lerpRgb(SCARLET_DEEP, SCARLET, t);
            float cr = ((col >> 16) & 0xFF) / 255f;
            float cg = ((col >> 8) & 0xFF) / 255f;
            float cb = (col & 0xFF) / 255f;

            float size = SPORE_SIZE * sizeRand * (1.1f - 0.4f * t);

            emitSoftSpore(b, m, px, py, pz, size, cr, cg, cb, alpha,
                    rightX, rightY, rightZ, upX, upY, upZ, segments);
        }
    }

    private static void drawAeoniaInfectionField(BufferBuilder b, Matrix4f m,
                                                 float cx, float cyFoot, float cz,
                                                 float time, float fade, int seedId,
                                                 float rightX, float rightY, float rightZ,
                                                 float upX, float upY, float upZ, float detail) {
        float groundY = cyFoot + Y_OFFSET;

        float breath = 0.92f + 0.08f * Mth.sin(time * 1.2f + seedId * 0.5f);
        int discSegments = VisualLod.scaleSegments(AEONIA_GROUND_SEGMENTS, DISC_SEGMENTS_MIN, detail);
        int layers = VisualLod.keepLayer(detail, AEONIA_OUTER_KEEP_THRESHOLD)
                ? AEONIA_GROUND_LAYERS : AEONIA_GROUND_LAYERS - 1;

        for (int layer = 0; layer < layers; layer++) {
            float radius = AEONIA_FIELD_RADIUS * (1f - layer * 0.28f) * breath;
            if (radius <= 0.05f) {
                continue;
            }
            float centerAlpha = (AEONIA_GROUND_ALPHA - layer * 0.03f) * fade;
            if (centerAlpha <= 0f) {
                continue;
            }
            int col = lerpRgb(SCARLET_HAZE, SCARLET_DEEP, 0.4f + 0.4f * Mth.sin(time * 0.6f + layer * 1.3f + seedId));
            float cr = ((col >> 16) & 0xFF) / 255f;
            float cg = ((col >> 8) & 0xFF) / 255f;
            float cb = (col & 0xFF) / 255f;
            drawDisc(b, m, cx, groundY, cz, radius, discSegments, cr, cg, cb, centerAlpha);
        }

        // 按步长抽，不能截断：下标决定半径，截断后光环塌成中心一撮
        int drawnSpores = VisualLod.scale(AEONIA_FIELD_SPORES, detail);
        int sporeStep = Math.max(1, AEONIA_FIELD_SPORES / drawnSpores);
        int sporeSegments = VisualLod.scaleSegments(SPORE_SEGMENTS, SPORE_SEGMENTS_MIN, detail);

        for (int i = 0; i < AEONIA_FIELD_SPORES; i += sporeStep) {
            // 黄金角螺旋加 sqrt 半径，面积上分布均匀；ringFrac 按原始总数算，抽稀后留下的孢子位置不变
            float ringFrac = (i + 0.5f) / AEONIA_FIELD_SPORES;
            float baseRad = AEONIA_FIELD_RADIUS * (float) Math.sqrt(ringFrac);
            float baseAng = i * 2.399963f; // 黄金角（弧度）

            // 独立随机参数（种子基底与身上孢子区分，避免撞）
            long s = seedFor(seedId * 31 + 7, i);
            float phase = rngFloat(s);
            s = rngNext(s);
            float sizeRand = 0.7f + 0.6f * rngFloat(s);
            s = rngNext(s);
            float swirlDir = (rngFloat(s) - 0.5f) * 2f;
            s = rngNext(s);
            float twPhase = rngFloat(s) * TAU;

            float t = frac(time * AEONIA_RISE_SPEED + phase);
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
            float twinkle = 0.7f + 0.3f * Mth.sin(time * 2.5f + twPhase);
            float alpha = AEONIA_SPORE_ALPHA * env * twinkle * fade;
            if (alpha <= 0.01f) {
                continue;
            }

            float a = baseAng + t * AEONIA_SWIRL * swirlDir;
            float rr = baseRad + t * 0.3f;
            float gx = cx + (float) Math.cos(a) * rr;
            float gz = cz + (float) Math.sin(a) * rr;
            float gy = cyFoot + t * AEONIA_SPORE_HEIGHT + Y_OFFSET;

            int col = lerpRgb(SCARLET_DEEP, SCARLET, t);
            float cr = ((col >> 16) & 0xFF) / 255f;
            float cg = ((col >> 8) & 0xFF) / 255f;
            float cb = (col & 0xFF) / 255f;
            float size = AEONIA_SPORE_SIZE * sizeRand * (1.1f - 0.4f * t);

            emitSoftSpore(b, m, gx, gy, gz, size, cr, cg, cb, alpha,
                    rightX, rightY, rightZ, upX, upY, upZ, sporeSegments);
        }

        if (AEONIA_CORE_RING_COUNT > 0) {
            float rotAng = time * AEONIA_CORE_RING_SPEED;
            float ringY = cyFoot + AEONIA_CORE_RING_HEIGHT + Y_OFFSET;
            int drawnRing = VisualLod.scale(AEONIA_CORE_RING_COUNT, detail);
            int ringStep = Math.max(1, AEONIA_CORE_RING_COUNT / drawnRing);
            for (int i = 0; i < AEONIA_CORE_RING_COUNT; i += ringStep) {
                float a = rotAng + TAU * i / AEONIA_CORE_RING_COUNT;
                float px = cx + (float) Math.cos(a) * AEONIA_CORE_RING_RADIUS;
                float pz = cz + (float) Math.sin(a) * AEONIA_CORE_RING_RADIUS;
                float twinkle = 0.6f + 0.4f * Mth.sin(time * 4f + i * 0.8f);
                int col = lerpRgb(SCARLET_DEEP, SCARLET, 0.5f + 0.5f * Mth.sin(a * 2f + time));
                float cr = ((col >> 16) & 0xFF) / 255f;
                float cg = ((col >> 8) & 0xFF) / 255f;
                float cb = (col & 0xFF) / 255f;
                float alpha = 0.6f * twinkle * fade;
                emitSoftSpore(b, m, px, ringY, pz, AEONIA_CORE_RING_SIZE, cr, cg, cb, alpha,
                        rightX, rightY, rightZ, upX, upY, upZ, sporeSegments);
            }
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

    private static void emitSoftSpore(BufferBuilder b, Matrix4f m,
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

    private static long seedFor(int entityId, int sporeIndex) {
        long s = (entityId * 0x9E3779B97F4A7C15L) ^ ((sporeIndex + 1L) * 0x85EBCA6BL);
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

    private static int lerpRgb(int from, int to, float t) {
        if (t < 0f) {
            t = 0f;
        } else if (t > 1f) {
            t = 1f;
        }
        int fr = (from >> 16) & 0xFF, fg = (from >> 8) & 0xFF, fb = from & 0xFF;
        int tr = (to >> 16) & 0xFF, tg = (to >> 8) & 0xFF, tb = to & 0xFF;
        int r = Math.round(fr + (tr - fr) * t);
        int g = Math.round(fg + (tg - fg) * t);
        int bl = Math.round(fb + (tb - fb) * t);
        return (r << 16) | (g << 8) | bl;
    }
}
