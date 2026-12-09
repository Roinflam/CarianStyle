package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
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

// 锚在自己身上的演出（血刃、黄金律法）全部压在 SELF_MAX_HEIGHT 以下、画在地面上：第一人称相机在胸口高度朝前，立起来的东西会糊在脸上；锚在目标上的可以有高度。
// 类型号 11、13、15、16 空着，也不把 17、18 往前挪：两端版本不一致时会把一种特效当成另一种播。
// 要调 VisualLod.countInstance()，拥挤度全局共享，少登记一个别的渲染器就削得不够。角度均布的元素按步长抽取不截断，否则只剩一侧；双环、法环小环、十字和起手爆闪不削。
// 缩尺寸时不动线宽：图形小了线再细就看不见了。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class CombatArtBurstRenderer {

    private static final double CULL = 64.0;
    private static final double CULL_SQR = CULL * CULL;
    private static final float TAU = (float) (Math.PI * 2.0);
    // 防 z-fighting
    private static final float Y_OFFSET = 0.02f;

    // 第一人称相机约 1.62 格高、朝正前方，贴在自己身上的东西超过这个高度就进视野；0.65 大致是低头才看得见的高度
    private static final float SELF_MAX_HEIGHT = 0.65f;

    // 只给锚在目标上的演出用，自身锚定的不能用，见 SELF_MAX_HEIGHT
    private static final float CHEST_HEIGHT = 1.0f;

    // 不设下限的话贴脸时会被当成远处的小东西降细节
    private static final double MIN_VISUAL_RADIUS = 2.0;

    private static final float FLASH_WINDOW = 0.18f;
    private static final float FLASH_SIZE_RATIO = 0.6f;
    private static final float FLASH_ALPHA = 0.95f;
    // 贴地闪，在胸口闪等于在脸上开了一盏灯
    private static final float FLASH_SELF_HEIGHT = 0.12f;

    private static final int FLASH_WHITE = 0xFFFFFF;

    // 血刃：暗红在泥土、石头、夜里基本看不见，所以用这么亮的红
    private static final int BLOOD_MAIN = 0xE81830;
    private static final int BLOOD_SPLASH = 0xFF7A78;
    private static final int BLOOD_DEEP = 0x8A0C18;

    private static final int STONE_PALE = 0xB8B0A0;
    private static final int STONE_DARK = 0x7A6E5E;
    private static final int STONE_MANA = 0x9A7ADC;

    private static final int LAW_GOLD = 0xFFD86A;
    private static final int LAW_WHITE = 0xFFFBEA;
    private static final int LAW_DARK = 0xA8781C;

    private static final int SKY_WHITE = 0xE0F4FF;
    private static final int SKY_BLUE = 0x5AB4F0;
    private static final int SKY_DEEP = 0x2A6A9A;

    private static final int HARD_IRON = 0xD8D8D0;
    private static final int HARD_GOLD = 0xF0BC48;
    private static final int HARD_DARK = 0x5A564E;

    // C_ 开头的是类加载时解包一次、一直复用的颜色数组，只读：传给 VisualColor.*Into 当 dst 会把这个配色永久改掉
    private static final float[] C_FLASH = VisualColor.constant(FLASH_WHITE);
    private static final float[] C_BLOOD_MAIN = VisualColor.constant(BLOOD_MAIN);
    private static final float[] C_BLOOD_SPLASH = VisualColor.constant(BLOOD_SPLASH);
    private static final float[] C_BLOOD_DEEP = VisualColor.constant(BLOOD_DEEP);
    private static final float[] C_STONE_PALE = VisualColor.constant(STONE_PALE);
    private static final float[] C_STONE_DARK = VisualColor.constant(STONE_DARK);
    private static final float[] C_STONE_MANA = VisualColor.constant(STONE_MANA);
    private static final float[] C_LAW_GOLD = VisualColor.constant(LAW_GOLD);
    private static final float[] C_LAW_WHITE = VisualColor.constant(LAW_WHITE);
    private static final float[] C_LAW_DARK = VisualColor.constant(LAW_DARK);
    private static final float[] C_SKY_WHITE = VisualColor.constant(SKY_WHITE);
    private static final float[] C_SKY_BLUE = VisualColor.constant(SKY_BLUE);
    private static final float[] C_SKY_DEEP = VisualColor.constant(SKY_DEEP);
    private static final float[] C_HARD_IRON = VisualColor.constant(HARD_IRON);
    private static final float[] C_HARD_GOLD = VisualColor.constant(HARD_GOLD);
    private static final float[] C_HARD_DARK = VisualColor.constant(HARD_DARK);

    private static final int RING_SEGMENTS_MIN = 12;
    private static final int PLANE_RING_SEGMENTS_MIN = 10;
    private static final float DEBRIS_KEEP_THRESHOLD = 0.4f;
    private static final float DETAIL_LINE_KEEP_THRESHOLD = 0.45f;

    // 原作《血刃》射出的是细长新月，跨度大了就成了《鲜血斩击》（blood_slash）那种环绕自身的爆发
    private static final float BLOOD_CRESCENT_SPAN = 1.6f;
    private static final float BLOOD_CRESCENT_CURVE = 0.72f;
    private static final float BLOOD_CRESCENT_TRAVEL = 1.85f;
    private static final float BLOOD_CRESCENT_HEIGHT = 0.3f;
    private static final float BLOOD_CRESCENT_THICK = 0.2f;
    private static final float BLOOD_CRESCENT_RATIO = 0.62f;
    private static final int BLOOD_CRESCENT_SEGMENTS = 18;

    private static final float BLOOD_RING_RATIO = 0.32f;
    // 贴地图形太细会被地表纹理吃掉
    private static final float BLOOD_RING_HALF = 0.2f;
    private static final int BLOOD_SPLAT_COUNT = 7;
    private static final float BLOOD_SPLAT_HALF = 0.1f;
    // 做高就挡视野了
    private static final float BLOOD_FOUNT_HEIGHT = 0.3f;
    private static final float BLOOD_FOUNT_HALF = 0.14f;
    private static final int BLOOD_DROP_COUNT = 9;
    private static final float BLOOD_DROP_APEX = 0.45f;

    private static final float STONE_SIGIL_RATIO = 0.5f;
    private static final float STONE_SIGIL_RING_HALF = 0.045f;
    private static final int STONE_SIGIL_SPOKES = 6;
    private static final float STONE_SIGIL_SPOKE_HALF = 0.03f;
    private static final float STONE_SIGIL_RATIO_IN = 0.12f;

    // 故意做大做笨，小了就像一颗普通法术弹丸，没有反差
    private static final float STONE_ROCK_SIZE = 0.42f;
    private static final float STONE_SWING_SPAN = 2.4f;
    private static final float STONE_SWING_RADIUS = 0.85f;
    private static final float STONE_SWING_HEIGHT = 0.7f;
    private static final float STONE_SWING_RATIO = 0.3f;

    private static final float STONE_IMPACT_RATIO = 0.4f;
    private static final float STONE_IMPACT_HALF = 0.19f;
    private static final int STONE_SHARD_COUNT = 8;
    private static final int STONE_CHUNK_COUNT = 6;
    private static final float STONE_CHUNK_SIZE = 0.1f;
    private static final float STONE_CHUNK_SPREAD = 0.9f;

    private static final float LAW_OUTER_RATIO = 1.0f;
    private static final float LAW_INNER_RATIO = 0.72f;
    private static final float LAW_RING_HALF = 0.06f;
    // 十二分圆读起来像星盘、钟面；八道太稀，十六道在小尺寸下糊成一片
    private static final int LAW_SPOKE_COUNT = 12;
    private static final float LAW_SPOKE_HALF = 0.038f;
    // 艾尔登法环的样子就是大环里套一个偏心小环，同心就成了普通的圆
    private static final float LAW_ELDEN_OFFSET_RATIO = 0.26f;
    private static final float LAW_ELDEN_RATIO = 0.34f;
    private static final float LAW_ELDEN_HALF = 0.05f;
    // 半透明底盘，符印在杂色地面上才立得住
    private static final float LAW_DISC_RATIO = 0.66f;
    private static final float LAW_OPEN_RATIO = 0.22f;
    private static final int LAW_MOTE_COUNT = 8;

    private static final float SKY_ARROW_TOP = 6.5f;
    private static final float SKY_ARROW_HALF = 0.12f;
    private static final float SKY_DIVE_RATIO = 0.28f;
    private static final float SKY_BURST_HEIGHT = 1.15f;
    private static final float SKY_BURST_RATIO = 0.55f;
    private static final float SKY_BURST_RADIUS_RATIO = 1.35f;
    private static final float SKY_BURST_HALF = 0.18f;
    private static final int SKY_SPIKE_COUNT = 8;
    private static final float SKY_SPIKE_LENGTH = 1.35f;
    private static final float SKY_SPIKE_HALF = 0.1f;
    private static final float SKY_COLUMN_DROP = 5.0f;
    private static final float SKY_COLUMN_HALF = 0.22f;

    private static final float HARD_CROSS_LENGTH = 1.05f;
    private static final float HARD_CROSS_HALF = 0.14f;
    private static final float HARD_CROSS_RATIO = 0.22f;
    private static final float HARD_RING_RADIUS_RATIO = 1.15f;
    private static final float HARD_RING_TRAVEL = 1.4f;
    private static final float HARD_RING_HALF = 0.14f;
    private static final float HARD_RING_RATIO = 0.65f;
    private static final int HARD_SPARK_COUNT = 10;

    private CombatArtBurstRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 放在实体查询和几何计算之前，放进循环里就只省了绘制，SharedEntityQuery 和遍历照付
        if (!VisualToggle.isEnabled(VisualEffectType.COMBAT_ART_BURST)) {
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
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }

        Matrix4f matrix = VisualBatch.matrix();
        long now = System.currentTimeMillis();

        for (CombatArtEffectManager.CombatArtEffect fx : list) {
            if (!isHandled(fx.type)) {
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

            double visualRadius = Math.max(fx.radius, MIN_VISUAL_RADIUS);
            double edge = Math.max(0.0, Math.sqrt(distSqr) - visualRadius);
            float detail = VisualLod.detail(edge * edge);
            VisualLod.countInstance();

            float rx = (float) dx;
            float ryFoot = (float) dy;
            float rz = (float) dz;

            boolean selfAnchored = isSelfAnchored(fx.type);
            float flashY = selfAnchored ? FLASH_SELF_HEIGHT : CHEST_HEIGHT;
            drawImpactFlash(builder, matrix, rx, ryFoot + flashY, rz, fx.radius, p);

            switch (fx.type) {
                case CombatArtEffectPacket.TYPE_BLOOD_BLADE ->
                        drawBloodBlade(builder, matrix, rx, ryFoot, rz, fx.radius, fx.baseAngle, p, detail);
                case CombatArtEffectPacket.TYPE_WAVE_STONE ->
                        drawWaveStone(builder, matrix, rx, ryFoot, rz, fx.radius, fx.baseAngle, p, detail);
                case CombatArtEffectPacket.TYPE_GOLDEN_LAW ->
                        drawGoldenLaw(builder, matrix, rx, ryFoot, rz, fx.radius, fx.baseAngle, p, detail);
                case CombatArtEffectPacket.TYPE_SKY_SHOT ->
                        drawSkyShot(builder, matrix, rx, ryFoot, rz, fx.radius, fx.baseAngle, p, detail);
                case CombatArtEffectPacket.TYPE_HARD_ARROW ->
                        drawHardArrow(builder, matrix, rx, ryFoot, rz, fx.radius, fx.baseAngle, p, detail);
                default -> {
                    // isHandled 已经筛过，走不到这里；留着只是让 switch 完备
                }
            }
        }
    }

    // 单独拎出来，主循环在距离裁剪之前就能跳过别的渲染器的特效
    private static boolean isHandled(int type) {
        return type == CombatArtEffectPacket.TYPE_BLOOD_BLADE
                || type == CombatArtEffectPacket.TYPE_WAVE_STONE
                || type == CombatArtEffectPacket.TYPE_GOLDEN_LAW
                || type == CombatArtEffectPacket.TYPE_SKY_SHOT
                || type == CombatArtEffectPacket.TYPE_HARD_ARROW;
    }

    // 返回 true 的演出永远不能在胸口高度画东西，见 SELF_MAX_HEIGHT
    private static boolean isSelfAnchored(int type) {
        return type == CombatArtEffectPacket.TYPE_BLOOD_BLADE
                || type == CombatArtEffectPacket.TYPE_GOLDEN_LAW;
    }

    // 可见性的最后保险，余光扫到亮度变化就够了，不参与 LOD 削减。
    // 三层同心菱形是为了中心过曝、边缘辉散，单层会读成一个几何贴片
    private static void drawImpactFlash(BufferBuilder b, Matrix4f m,
                                        float cx, float cy, float cz,
                                        float radius, float p) {
        if (p >= FLASH_WINDOW) {
            return;
        }
        float k = 1f - p / FLASH_WINDOW;
        float intensity = k * k;
        if (intensity <= 0.01f) {
            return;
        }
        float base = radius * FLASH_SIZE_RATIO;

        billboardDiamond(b, m, cx, cy, cz, base * (0.7f + 0.8f * k),
                C_FLASH, FLASH_ALPHA * 0.3f * intensity);
        billboardDiamond(b, m, cx, cy, cz, base * (0.4f + 0.5f * k),
                C_FLASH, FLASH_ALPHA * 0.6f * intensity);
        billboardDiamond(b, m, cx, cy, cz, base * (0.18f + 0.22f * k),
                C_FLASH, FLASH_ALPHA * intensity);
    }

    // 原型是《血刃》朝正前方射出的细长新月，不是《鲜血斩击》在身周甩出的爆发，后者归 blood_slash。
    // 原作的新月齐腰高，那个高度在第一人称里正好糊住准星，这里压低贴地掠出去
    private static void drawBloodBlade(BufferBuilder b, Matrix4f m,
                                       float cx, float cyFoot, float cz,
                                       float radius, float baseAngle, float p, float detail) {
        float fade = 1f - smoothstep(0.5f, 1f, p);
        if (fade <= 0f) {
            return;
        }
        float groundY = cyFoot + Y_OFFSET;

        float waveP = clamp01((p - 0.06f) / BLOOD_CRESCENT_RATIO);
        if (waveP > 0f) {
            // 曲率半径不变、向前平移的是圆心；改成圆心固定、半径变大，就成了从脚下扩散的冲击波，那是《鲜血斩击》的样子
            float travel = radius * BLOOD_CRESCENT_TRAVEL * easeOutCubic(waveP);
            float curve = radius * BLOOD_CRESCENT_CURVE;
            float fwdX = Mth.cos(baseAngle);
            float fwdZ = Mth.sin(baseAngle);
            float ccx = cx + fwdX * travel;
            float ccz = cz + fwdZ * travel;

            float wf = (1f - waveP) * fade;
            float thick = BLOOD_CRESCENT_THICK * (1f - waveP * 0.4f);
            int segments = VisualLod.scaleSegments(BLOOD_CRESCENT_SEGMENTS,
                    RING_SEGMENTS_MIN, detail);
            float start = baseAngle - BLOOD_CRESCENT_SPAN * 0.5f;
            float waveY = cyFoot + BLOOD_CRESCENT_HEIGHT;

            arcBand(b, m, ccx, waveY, ccz, curve - thick * 1.9f, curve + thick * 1.9f,
                    start, BLOOD_CRESCENT_SPAN, 1f, segments, C_BLOOD_DEEP, 0.45f * wf);
            arcBand(b, m, ccx, waveY, ccz, curve - thick, curve + thick,
                    start, BLOOD_CRESCENT_SPAN, 1f, segments, C_BLOOD_MAIN, 0.95f * wf);
            arcBand(b, m, ccx, waveY, ccz, curve - thick * 0.32f, curve + thick * 0.32f,
                    start, BLOOD_CRESCENT_SPAN, 1f, segments, C_BLOOD_SPLASH, 0.75f * wf);
        }

        float ringP = clamp01(p / BLOOD_RING_RATIO);
        if (ringP > 0f) {
            float rr = radius * 0.62f * easeOutCubic(ringP);
            float rf = (1f - ringP * 0.7f) * fade;
            int segments = VisualLod.scaleSegments(24, RING_SEGMENTS_MIN, detail);
            ring(b, m, cx, groundY, cz, rr, segments, BLOOD_RING_HALF,
                    C_BLOOD_MAIN, 0.9f * rf);
            ring(b, m, cx, groundY, cz, rr, segments, BLOOD_RING_HALF * 0.4f,
                    C_BLOOD_SPLASH, 0.75f * rf);
        }

        float splatP = clamp01(p / 0.3f);
        if (splatP > 0f) {
            int drawn = VisualLod.scale(BLOOD_SPLAT_COUNT, detail);
            int step = Math.max(1, BLOOD_SPLAT_COUNT / drawn);
            float grow = easeOutCubic(splatP);
            float splatFade = (1f - smoothstep(0.45f, 0.95f, p)) * fade;
            for (int i = 0; i < BLOOD_SPLAT_COUNT; i += step) {
                // 用原始条数算角度，削减后剩下的方位不变
                float ang = baseAngle + TAU * i / BLOOD_SPLAT_COUNT;
                long sd = seedFor((int) (baseAngle * 1000f), i + 20);
                float lenRand = 0.55f + 0.7f * rngFloat(sd);

                float inner = radius * 0.14f;
                float outer = radius * 0.78f * lenRand * grow;
                if (outer <= inner) {
                    continue;
                }
                float ca = Mth.cos(ang);
                float sa = Mth.sin(ang);
                line(b, m, cx + ca * inner, cz + sa * inner,
                        cx + ca * outer, cz + sa * outer, groundY,
                        BLOOD_SPLAT_HALF, C_BLOOD_MAIN, 0.9f * splatFade, 0f);
            }
        }

        float fountP = clamp01(p / 0.26f);
        if (fountP > 0f) {
            float h = BLOOD_FOUNT_HEIGHT * easeOutCubic(fountP);
            float ff = (1f - smoothstep(0.3f, 0.75f, p)) * fade;
            crossQuad(b, m, cx, cyFoot, cz, cx, cyFoot + h, cz,
                    BLOOD_FOUNT_HALF * 1.9f, C_BLOOD_DEEP, 0.5f * ff, 0.05f * ff);
            crossQuad(b, m, cx, cyFoot, cz, cx, cyFoot + h, cz,
                    BLOOD_FOUNT_HALF, C_BLOOD_MAIN, 0.95f * ff, 0.2f * ff);
        }

        if (VisualLod.keepLayer(detail, DEBRIS_KEEP_THRESHOLD)) {
            float dropP = clamp01((p - 0.15f) / 0.85f);
            if (dropP > 0f) {
                int count = VisualLod.scale(BLOOD_DROP_COUNT, detail);
                for (int i = 0; i < count; i++) {
                    long sd = seedFor((int) (baseAngle * 1000f), i + 40);
                    float spread = (rngFloat(sd) - 0.5f) * BLOOD_CRESCENT_SPAN;
                    sd = rngNext(sd);
                    float speed = 0.55f + 0.85f * rngFloat(sd);
                    sd = rngNext(sd);
                    float sizeRand = 0.7f + 0.7f * rngFloat(sd);

                    float t = clamp01(dropP - i * 0.025f);
                    if (t <= 0f) {
                        continue;
                    }
                    float ang = baseAngle + spread;
                    float horiz = radius * (BLOOD_CRESCENT_TRAVEL + BLOOD_CRESCENT_CURVE)
                            * 0.75f * speed * easeOutCubic(t);
                    float vert = BLOOD_DROP_APEX * 4f * t * (1f - t);
                    float px = cx + Mth.cos(ang) * horiz;
                    float pz = cz + Mth.sin(ang) * horiz;
                    float py = cyFoot + Y_OFFSET + vert;

                    float a = (1f - t) * 0.9f * fade;
                    if (a <= 0.01f) {
                        continue;
                    }
                    billboardDiamond(b, m, px, py, pz,
                            radius * 0.055f * sizeRand, C_BLOOD_MAIN, a);
                }
            }
        }
    }

    // 画的是个梗：法阵一板一眼地亮起来，掏出来的却是一块石头，命中时法阵碎掉。石头本身不削
    private static void drawWaveStone(BufferBuilder b, Matrix4f m,
                                      float cx, float cyFoot, float cz,
                                      float radius, float baseAngle, float p, float detail) {
        float fade = 1f - smoothstep(0.45f, 1f, p);
        if (fade <= 0f) {
            return;
        }
        float swingY = cyFoot + STONE_SWING_HEIGHT;
        boolean impacted = p >= STONE_SWING_RATIO;

        if (!impacted) {
            float in = easeOutCubic(clamp01(p / STONE_SIGIL_RATIO_IN));
            float sr = radius * STONE_SIGIL_RATIO * in;
            if (sr > 0.06f) {
                int seg = VisualLod.scaleSegments(24, RING_SEGMENTS_MIN, detail);
                ring(b, m, cx, swingY, cz, sr, seg, STONE_SIGIL_RING_HALF,
                        C_STONE_MANA, 0.9f * fade);
                ring(b, m, cx, swingY, cz, sr * 0.6f, seg, STONE_SIGIL_RING_HALF * 0.7f,
                        C_STONE_MANA, 0.7f * fade);

                int drawn = VisualLod.scale(STONE_SIGIL_SPOKES, detail);
                int step = Math.max(1, STONE_SIGIL_SPOKES / drawn);
                for (int i = 0; i < STONE_SIGIL_SPOKES; i += step) {
                    // 用原始条数算角度，削减后剩下的方位不变
                    float ang = baseAngle + TAU * i / STONE_SIGIL_SPOKES;
                    float ca = Mth.cos(ang);
                    float sa = Mth.sin(ang);
                    line(b, m, cx + ca * sr * 0.6f, cz + sa * sr * 0.6f,
                            cx + ca * sr, cz + sa * sr, swingY,
                            STONE_SIGIL_SPOKE_HALF, C_STONE_MANA, 0.85f * fade, 0.85f * fade);
                }
            }
        }

        {
            float swing = easeOutCubic(clamp01(p / STONE_SWING_RATIO));
            float settle = impacted
                    ? clamp01((p - STONE_SWING_RATIO) / 0.18f)
                    : 0f;
            float ang = baseAngle + STONE_SWING_SPAN * (1f - swing) - STONE_SWING_SPAN * 0.5f;
            float dist = radius * STONE_SWING_RADIUS * (1f - swing * 0.72f)
                    + radius * 0.3f * settle;
            float px = cx + Mth.cos(ang) * dist;
            float pz = cz + Mth.sin(ang) * dist;
            float py = swingY + 0.18f * (1f - swing) + 0.12f * settle;

            float a = fade * (1f - settle * 0.85f);
            if (a > 0.01f) {
                long sd = seedFor((int) (baseAngle * 1000f), 7);
                float spin = rngFloat(sd) * TAU;
                // 不加光晕、不包魔力：一加光效就成了石属性法术弹
                billboardSquare(b, m, px, py, pz, STONE_ROCK_SIZE,
                        spin + swing * 2.6f, C_STONE_DARK, a);
                billboardSquare(b, m, px, py, pz, STONE_ROCK_SIZE * 0.66f,
                        spin + swing * 2.6f, C_STONE_PALE, a);
            }
        }

        if (!impacted) {
            return;
        }

        float post = clamp01((p - STONE_SWING_RATIO) / (1f - STONE_SWING_RATIO));

        float impactP = clamp01((p - STONE_SWING_RATIO) / STONE_IMPACT_RATIO);
        if (impactP > 0f && impactP < 1f) {
            float rr = radius * easeOutCubic(impactP);
            float rf = (1f - impactP) * fade;
            int seg = VisualLod.scaleSegments(26, RING_SEGMENTS_MIN, detail);
            ring(b, m, cx, swingY, cz, rr, seg, STONE_IMPACT_HALF, C_STONE_DARK, 0.6f * rf);
            ring(b, m, cx, swingY, cz, rr, seg, STONE_IMPACT_HALF * 0.5f, C_STONE_PALE, 0.9f * rf);
        }

        if (VisualLod.keepLayer(detail, DEBRIS_KEEP_THRESHOLD)) {
            int count = VisualLod.scale(STONE_SHARD_COUNT, detail);
            for (int i = 0; i < count; i++) {
                long sd = seedFor((int) (baseAngle * 1000f), i + 190);
                float ang = rngFloat(sd) * TAU;
                sd = rngNext(sd);
                float speed = 0.6f + 0.8f * rngFloat(sd);
                sd = rngNext(sd);
                float vert = (rngFloat(sd) - 0.35f) * 0.9f;

                float t = clamp01(post * 1.6f - i * 0.03f);
                if (t <= 0f) {
                    continue;
                }
                float dist = radius * 0.9f * speed * easeOutCubic(t);
                float a = (1f - t) * 0.9f * fade;
                if (a <= 0.01f) {
                    continue;
                }
                billboardDiamond(b, m,
                        cx + Mth.cos(ang) * dist, swingY + vert * t,
                        cz + Mth.sin(ang) * dist,
                        radius * 0.06f, C_STONE_MANA, a);
            }
        }

        if (VisualLod.keepLayer(detail, DEBRIS_KEEP_THRESHOLD)) {
            int count = VisualLod.scale(STONE_CHUNK_COUNT, detail);
            for (int i = 0; i < count; i++) {
                long sd = seedFor((int) (baseAngle * 1000f), i + 150);
                float ang = rngFloat(sd) * TAU;
                sd = rngNext(sd);
                float speed = 0.55f + 0.85f * rngFloat(sd);
                sd = rngNext(sd);
                float sizeRand = 0.65f + 0.7f * rngFloat(sd);
                sd = rngNext(sd);
                float spin = rngFloat(sd) * TAU;

                float t = clamp01(post - i * 0.05f);
                if (t <= 0f) {
                    continue;
                }
                float dist = radius * STONE_CHUNK_SPREAD * speed * easeOutCubic(t);
                float px = cx + Mth.cos(ang) * dist;
                float pz = cz + Mth.sin(ang) * dist;
                float py = swingY + 0.55f * t - 1.7f * t * t;
                if (py < cyFoot + Y_OFFSET) {
                    py = cyFoot + Y_OFFSET;
                }
                float a = (1f - t) * 0.9f * fade;
                if (a <= 0.01f) {
                    continue;
                }
                billboardSquare(b, m, px, py, pz, STONE_CHUNK_SIZE * sizeRand,
                        spin + t * 5.5f, C_STONE_PALE, a);
            }
        }
    }

    // 原作里黄金律法都是同心金环配辐条的圆形符印，所以不用方的；和其它金色演出靠「不动」区分，环不扩散、辐条不转。
    // 贴地：免疫正好在被围殴的时候触发，那时候挡视野最要命
    private static void drawGoldenLaw(BufferBuilder b, Matrix4f m,
                                      float cx, float cyFoot, float cz,
                                      float radius, float baseAngle, float p, float detail) {
        float fade = 1f - smoothstep(0.45f, 1f, p);
        if (fade <= 0f) {
            return;
        }
        float groundY = cyFoot + Y_OFFSET;
        float fx = Mth.cos(baseAngle);
        float fz = Mth.sin(baseAngle);

        float open = easeOutCubic(clamp01(p / LAW_OPEN_RATIO));
        float outerR = radius * LAW_OUTER_RATIO * open;
        float innerR = radius * LAW_INNER_RATIO * open;
        if (outerR <= 0.08f) {
            return;
        }
        int segments = VisualLod.scaleSegments(36, RING_SEGMENTS_MIN, detail);

        // halfWidth 等于半径画出来就是实心圆盘
        float discR = radius * LAW_DISC_RATIO * open;
        ring(b, m, cx, groundY, cz, discR, segments, discR, C_LAW_DARK, 0.3f * fade);

        ring(b, m, cx, groundY, cz, outerR, segments, LAW_RING_HALF, C_LAW_GOLD, 0.95f * fade);
        ring(b, m, cx, groundY, cz, innerR, segments, LAW_RING_HALF * 0.8f, C_LAW_GOLD, 0.9f * fade);

        float spokeP = clamp01((p - 0.12f) / 0.38f);
        if (spokeP > 0f) {
            int drawn = VisualLod.scale(LAW_SPOKE_COUNT, detail);
            int step = Math.max(1, LAW_SPOKE_COUNT / drawn);
            float grow = easeOutCubic(spokeP);
            for (int i = 0; i < LAW_SPOKE_COUNT; i += step) {
                // 用原始条数算角度，削减后剩下的方位不变
                float ang = baseAngle + TAU * i / LAW_SPOKE_COUNT;
                float ca = Mth.cos(ang);
                float sa = Mth.sin(ang);
                float from = innerR;
                float to = innerR + (outerR - innerR) * grow;
                if (to <= from) {
                    continue;
                }
                line(b, m, cx + ca * from, cz + sa * from,
                        cx + ca * to, cz + sa * to, groundY,
                        LAW_SPOKE_HALF, C_LAW_WHITE, 0.9f * fade, 0.9f * fade);
            }
        }

        float eldenP = clamp01((p - 0.18f) / 0.37f);
        if (eldenP > 0f) {
            float e = easeOutCubic(eldenP);
            float off = radius * LAW_ELDEN_OFFSET_RATIO;
            float er = radius * LAW_ELDEN_RATIO * e;
            if (er > 0.05f) {
                int eSeg = VisualLod.scaleSegments(24, RING_SEGMENTS_MIN, detail);
                ring(b, m, cx + fx * off, groundY, cz + fz * off, er, eSeg,
                        LAW_ELDEN_HALF, C_LAW_WHITE, 0.95f * fade);
            }
            billboardDiamond(b, m, cx, groundY + 0.04f, cz,
                    radius * 0.1f * e, C_LAW_WHITE, 0.85f * fade);
        }

        if (VisualLod.keepLayer(detail, DEBRIS_KEEP_THRESHOLD)) {
            float moteP = clamp01((p - 0.1f) / 0.7f);
            if (moteP > 0f) {
                int count = VisualLod.scale(LAW_MOTE_COUNT, detail);
                for (int i = 0; i < count; i++) {
                    long sd = seedFor((int) (baseAngle * 1000f), i + 90);
                    float ang = rngFloat(sd) * TAU;
                    sd = rngNext(sd);
                    float distRand = 0.35f + 0.6f * rngFloat(sd);
                    sd = rngNext(sd);
                    float speedRand = 0.6f + 0.7f * rngFloat(sd);

                    float t = clamp01(moteP - i * 0.05f);
                    if (t <= 0f) {
                        continue;
                    }
                    float dist = radius * 0.75f * distRand;
                    float py = cyFoot + SELF_MAX_HEIGHT * speedRand * t;
                    float a = (1f - t) * 0.85f * fade;
                    if (a <= 0.01f) {
                        continue;
                    }
                    billboardDiamond(b, m,
                            cx + Mth.cos(ang) * dist, py, cz + Mth.sin(ang) * dist,
                            radius * 0.05f, C_LAW_WHITE, a);
                }
            }
        }
    }

    // 目标至少高出射手 5 格，实战多在十几格外，环小了投影只有指甲盖大；从爆点垂下的光柱把一个点变成竖直长线，远处最容易被余光看到。
    // 爆环画在目标高度、不落地，脚下的落点环贴地，一高一低表达落差
    private static void drawSkyShot(BufferBuilder b, Matrix4f m,
                                    float cx, float cyFoot, float cz,
                                    float radius, float baseAngle, float p, float detail) {
        float fade = 1f - smoothstep(0.55f, 1f, p);
        if (fade <= 0f) {
            return;
        }
        float burstY = cyFoot + SKY_BURST_HEIGHT;

        float dive = easeOutCubic(clamp01(p / SKY_DIVE_RATIO));
        if (dive > 0f) {
            float headY = cyFoot + SKY_ARROW_TOP + (burstY - cyFoot - SKY_ARROW_TOP) * dive;
            float tailY = headY + 2.6f * (1f - dive * 0.5f);
            crossQuad(b, m, cx, tailY, cz, cx, headY, cz,
                    SKY_ARROW_HALF * 2.8f, C_SKY_DEEP, 0.06f * fade, 0.35f * fade);
            crossQuad(b, m, cx, tailY, cz, cx, headY, cz,
                    SKY_ARROW_HALF, C_SKY_BLUE, 0.18f * fade, 0.9f * fade);
            crossQuad(b, m, cx, tailY, cz, cx, headY, cz,
                    SKY_ARROW_HALF * 0.4f, C_SKY_WHITE, 0.25f * fade, fade);
            billboardDiamond(b, m, cx, headY, cz, radius * 0.2f, C_SKY_WHITE, 0.95f * fade);
        }

        float burstP = clamp01((p - 0.2f) / SKY_BURST_RATIO);
        if (burstP > 0f && burstP < 1f) {
            float rr = radius * SKY_BURST_RADIUS_RATIO * easeOutCubic(burstP);
            float bf = (1f - burstP) * fade;
            int segments = VisualLod.scaleSegments(32, RING_SEGMENTS_MIN, detail);
            ring(b, m, cx, burstY, cz, rr, segments, SKY_BURST_HALF, C_SKY_WHITE, 0.95f * bf);
            ring(b, m, cx, burstY, cz, rr * 1.28f, segments, SKY_BURST_HALF * 0.75f,
                    C_SKY_BLUE, 0.6f * bf);
        }

        float spikeP = clamp01((p - 0.22f) / 0.4f);
        if (spikeP > 0f) {
            int drawn = VisualLod.scale(SKY_SPIKE_COUNT, detail);
            int step = Math.max(1, SKY_SPIKE_COUNT / drawn);
            float grow = easeOutCubic(spikeP);
            float sf = (1f - smoothstep(0.5f, 0.9f, p)) * fade;
            for (int i = 0; i < SKY_SPIKE_COUNT; i += step) {
                // 用原始条数算角度，削减后剩下的方位不变
                float ang = baseAngle + TAU * i / SKY_SPIKE_COUNT;
                float ca = Mth.cos(ang);
                float sa = Mth.sin(ang);
                float inner = radius * 0.2f;
                float outer = radius * SKY_SPIKE_LENGTH * grow;
                line(b, m, cx + ca * inner, cz + sa * inner,
                        cx + ca * outer, cz + sa * outer, burstY,
                        SKY_SPIKE_HALF, C_SKY_WHITE, 0.9f * sf, 0f);
            }
        }

        float colP = clamp01((p - 0.25f) / 0.75f);
        if (colP > 0f) {
            float drop = SKY_COLUMN_DROP * easeOutCubic(colP);
            float cf = (1f - colP) * 0.7f * fade;
            crossQuad(b, m, cx, burstY, cz, cx, burstY - drop, cz,
                    SKY_COLUMN_HALF, C_SKY_BLUE, 0.55f * cf, 0f);
            crossQuad(b, m, cx, burstY, cz, cx, burstY - drop, cz,
                    SKY_COLUMN_HALF * 0.4f, C_SKY_WHITE, 0.7f * cf, 0f);
        }

        float dustP = clamp01((p - 0.28f) / 0.57f);
        if (dustP > 0f && dustP < 1f) {
            float rr = radius * 1.2f * easeOutCubic(dustP);
            int segments = VisualLod.scaleSegments(24, RING_SEGMENTS_MIN, detail);
            ring(b, m, cx, cyFoot + Y_OFFSET, cz, rr, segments, 0.13f,
                    C_SKY_DEEP, 0.45f * (1f - dustP) * fade);
        }
    }

    // 不用沿箭道排的几层同心环：同一视线方向上会叠成一团同心圆，看不出方向；改成一个边退边张开的单环。
    // 不画地面龟裂：硬箭常射中空中、水面的目标，龟裂会浮在半空
    private static void drawHardArrow(BufferBuilder b, Matrix4f m,
                                      float cx, float cyFoot, float cz,
                                      float radius, float baseAngle, float p, float detail) {
        float fade = 1f - smoothstep(0.4f, 1f, p);
        if (fade <= 0f) {
            return;
        }
        float fwdX = Mth.cos(baseAngle);
        float fwdZ = Mth.sin(baseAngle);
        float ux = 0f, uy = 1f, uz = 0f;
        float wx = -fwdZ, wy = 0f, wz = fwdX;
        float chestY = cyFoot + CHEST_HEIGHT;

        float cross = easeOutCubic(clamp01(p / HARD_CROSS_RATIO));
        if (cross > 0f) {
            float len = radius * HARD_CROSS_LENGTH * cross;
            float crossFade = (1f - smoothstep(0.3f, 0.85f, p)) * fade;
            planeTaper(b, m, cx, chestY, cz, ux, uy, uz, wx, wy, wz, 0f, 0f, 0f, len,
                    HARD_CROSS_HALF, C_HARD_IRON, 0.95f * crossFade);
            planeTaper(b, m, cx, chestY, cz, ux, uy, uz, wx, wy, wz, 0f, 0f, 0f, -len,
                    HARD_CROSS_HALF, C_HARD_IRON, 0.95f * crossFade);
            planeTaper(b, m, cx, chestY, cz, ux, uy, uz, wx, wy, wz, 0f, 0f, len, 0f,
                    HARD_CROSS_HALF, C_HARD_IRON, 0.95f * crossFade);
            planeTaper(b, m, cx, chestY, cz, ux, uy, uz, wx, wy, wz, 0f, 0f, -len, 0f,
                    HARD_CROSS_HALF, C_HARD_IRON, 0.95f * crossFade);
            float coreLen = len * 0.42f;
            planeTaper(b, m, cx, chestY, cz, ux, uy, uz, wx, wy, wz, 0f, 0f, 0f, coreLen,
                    HARD_CROSS_HALF * 0.55f, C_HARD_GOLD, crossFade);
            planeTaper(b, m, cx, chestY, cz, ux, uy, uz, wx, wy, wz, 0f, 0f, 0f, -coreLen,
                    HARD_CROSS_HALF * 0.55f, C_HARD_GOLD, crossFade);
            planeTaper(b, m, cx, chestY, cz, ux, uy, uz, wx, wy, wz, 0f, 0f, coreLen, 0f,
                    HARD_CROSS_HALF * 0.55f, C_HARD_GOLD, crossFade);
            planeTaper(b, m, cx, chestY, cz, ux, uy, uz, wx, wy, wz, 0f, 0f, -coreLen, 0f,
                    HARD_CROSS_HALF * 0.55f, C_HARD_GOLD, crossFade);
        }

        float ringP = clamp01((p - 0.08f) / HARD_RING_RATIO);
        if (ringP > 0f && ringP < 1f) {
            float e = easeOutCubic(ringP);
            float back = radius * HARD_RING_TRAVEL * e;
            float rr = radius * HARD_RING_RADIUS_RATIO * e;
            if (rr > 0.06f) {
                float rf = (1f - ringP) * fade;
                int segs = VisualLod.scaleSegments(24, PLANE_RING_SEGMENTS_MIN, detail);
                float ringX = cx - fwdX * back;
                float ringZ = cz - fwdZ * back;
                planeRing(b, m, ringX, chestY, ringZ, ux, uy, uz, wx, wy, wz,
                        rr - HARD_RING_HALF, rr + HARD_RING_HALF, segs, 0f,
                        C_HARD_IRON, 0.9f * rf, 0.9f * rf);
                planeRing(b, m, ringX, chestY, ringZ, ux, uy, uz, wx, wy, wz,
                        rr - HARD_RING_HALF * 0.35, rr + HARD_RING_HALF * 0.35, segs, 0f,
                        C_HARD_GOLD, 0.75f * rf, 0.75f * rf);
            }
        }

        if (VisualLod.keepLayer(detail, DEBRIS_KEEP_THRESHOLD)) {
            float sparkP = clamp01((p - 0.05f) / 0.95f);
            if (sparkP > 0f) {
                int count = VisualLod.scale(HARD_SPARK_COUNT, detail);
                for (int i = 0; i < count; i++) {
                    long s = seedFor((int) (baseAngle * 1000f), i + 130);
                    float spreadAng = (rngFloat(s) - 0.5f) * 1.4f;
                    s = rngNext(s);
                    float speed = 0.55f + 0.9f * rngFloat(s);
                    s = rngNext(s);
                    float vertOff = (rngFloat(s) - 0.45f) * 1.2f;
                    s = rngNext(s);
                    float sizeRand = 0.6f + 0.8f * rngFloat(s);

                    float t = clamp01(sparkP - i * 0.03f);
                    if (t <= 0f) {
                        continue;
                    }
                    float ang = baseAngle + (float) Math.PI + spreadAng;
                    float dist = radius * 1.5f * speed * easeOutCubic(t);
                    float px = cx + Mth.cos(ang) * dist;
                    float pz = cz + Mth.sin(ang) * dist;
                    float py = chestY + vertOff * t * 0.8f;

                    float a = (1f - t) * 0.95f * fade;
                    if (a <= 0.01f) {
                        continue;
                    }
                    billboardDiamond(b, m, px, py, pz,
                            radius * 0.05f * sizeRand, C_HARD_GOLD, a);
                    billboardDiamond(b, m, px, py, pz,
                            radius * 0.022f * sizeRand, C_HARD_IRON, a);
                }
            }
        }
    }

    // 平面坐标 (pu, pv) 映射到世界：P = center + w·pu + u·pv，u 是世界上方，w 是朝向的正右方

    private static void planeLine(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float ux, float uy, float uz,
                                  float wx, float wy, float wz,
                                  double px1, double py1, double px2, double py2,
                                  double hw, float[] col, float a1, float a2) {
        planeTaperInner(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz,
                px1, py1, px2, py2, hw, hw, col, a1, a2);
    }

    private static void planeTaper(BufferBuilder b, Matrix4f m,
                                   float cx, float cy, float cz,
                                   float ux, float uy, float uz,
                                   float wx, float wy, float wz,
                                   double px1, double py1, double px2, double py2,
                                   double hwRoot, float[] col, float alpha) {
        planeTaperInner(b, m, cx, cy, cz, ux, uy, uz, wx, wy, wz,
                px1, py1, px2, py2, hwRoot, hwRoot * 0.08, col, alpha, 0f);
    }

    private static void planeTaperInner(BufferBuilder b, Matrix4f m,
                                        float cx, float cy, float cz,
                                        float ux, float uy, float uz,
                                        float wx, float wy, float wz,
                                        double px1, double py1, double px2, double py2,
                                        double hw1, double hw2, float[] col, float a1, float a2) {
        if (a1 <= 0.004f && a2 <= 0.004f) {
            return;
        }
        double ddx = px2 - px1;
        double ddy = py2 - py1;
        double len = Math.sqrt(ddx * ddx + ddy * ddy);
        if (len < 1.0e-6) {
            return;
        }
        double n1x = -ddy / len * hw1;
        double n1y = ddx / len * hw1;
        double n2x = -ddy / len * hw2;
        double n2y = ddx / len * hw2;

        float r = col[0], g = col[1], bl = col[2];

        float ax1 = cx + wx * (float) (px1 + n1x) + ux * (float) (py1 + n1y);
        float ay1 = cy + wy * (float) (px1 + n1x) + uy * (float) (py1 + n1y);
        float az1 = cz + wz * (float) (px1 + n1x) + uz * (float) (py1 + n1y);
        float ax2 = cx + wx * (float) (px1 - n1x) + ux * (float) (py1 - n1y);
        float ay2 = cy + wy * (float) (px1 - n1x) + uy * (float) (py1 - n1y);
        float az2 = cz + wz * (float) (px1 - n1x) + uz * (float) (py1 - n1y);
        float bx1 = cx + wx * (float) (px2 + n2x) + ux * (float) (py2 + n2y);
        float by1 = cy + wy * (float) (px2 + n2x) + uy * (float) (py2 + n2y);
        float bz1 = cz + wz * (float) (px2 + n2x) + uz * (float) (py2 + n2y);
        float bx2 = cx + wx * (float) (px2 - n2x) + ux * (float) (py2 - n2y);
        float by2 = cy + wy * (float) (px2 - n2x) + uy * (float) (py2 - n2y);
        float bz2 = cz + wz * (float) (px2 - n2x) + uz * (float) (py2 - n2y);

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx1, by1, bz1).color(r, g, bl, a2).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();

        b.vertex(m, ax1, ay1, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx2, by2, bz2).color(r, g, bl, a2).endVertex();
        b.vertex(m, ax2, ay2, az2).color(r, g, bl, a1).endVertex();
    }

    private static void planeRing(BufferBuilder b, Matrix4f m,
                                  float cx, float cy, float cz,
                                  float ux, float uy, float uz,
                                  float wx, float wy, float wz,
                                  double rInner, double rOuter, int segments, float rot,
                                  float[] col, float alphaInner, float alphaOuter) {
        if (rOuter <= rInner || segments < 3 || rInner < 0.0) {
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

            float ox0 = cx + (wx * prevCos + ux * prevSin) * ro;
            float oy0 = cy + (wy * prevCos + uy * prevSin) * ro;
            float oz0 = cz + (wz * prevCos + uz * prevSin) * ro;
            float ox1 = cx + (wx * ca + ux * sa) * ro;
            float oy1 = cy + (wy * ca + uy * sa) * ro;
            float oz1 = cz + (wz * ca + uz * sa) * ro;
            float ix0 = cx + (wx * prevCos + ux * prevSin) * ri;
            float iy0 = cy + (wy * prevCos + uy * prevSin) * ri;
            float iz0 = cz + (wz * prevCos + uz * prevSin) * ri;
            float ix1 = cx + (wx * ca + ux * sa) * ri;
            float iy1 = cy + (wy * ca + uy * sa) * ri;
            float iz1 = cz + (wz * ca + uz * sa) * ri;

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

    private static void ring(BufferBuilder b, Matrix4f m,
                             float cx, float cy, float cz, float radius, int segments,
                             float halfWidth, float[] col, float alpha) {
        if (alpha <= 0.004f || radius <= 1.0e-4f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float rInner = Math.max(0f, radius - halfWidth);
        float rOuter = radius + halfWidth;
        // 相邻两段共用端点，每段只算一次 cos/sin；ring() 调得最密，这里省下的比哪个演出削顶点都多
        float prevCos = 1f;
        float prevSin = 0f;
        for (int i = 0; i < segments; i++) {
            float a1 = TAU * (i + 1) / segments;
            float cos1 = Mth.cos(a1);
            float sin1 = Mth.sin(a1);

            float ox0 = cx + rOuter * prevCos;
            float oz0 = cz + rOuter * prevSin;
            float ox1 = cx + rOuter * cos1;
            float oz1 = cz + rOuter * sin1;
            float ix0 = cx + rInner * prevCos;
            float iz0 = cz + rInner * prevSin;
            float ix1 = cx + rInner * cos1;
            float iz1 = cz + rInner * sin1;

            prevCos = cos1;
            prevSin = sin1;

            b.vertex(m, ox0, cy, oz0).color(r, g, bl, alpha).endVertex();
            b.vertex(m, ox1, cy, oz1).color(r, g, bl, alpha).endVertex();
            b.vertex(m, ix1, cy, iz1).color(r, g, bl, alpha).endVertex();

            b.vertex(m, ox0, cy, oz0).color(r, g, bl, alpha).endVertex();
            b.vertex(m, ix1, cy, iz1).color(r, g, bl, alpha).endVertex();
            b.vertex(m, ix0, cy, iz0).color(r, g, bl, alpha).endVertex();
        }
    }

    private static void arcBand(BufferBuilder b, Matrix4f m,
                                float cx, float cy, float cz,
                                float rInner, float rOuter,
                                float startAngle, float span, float sweep,
                                int segments, float[] col, float alpha) {
        if (sweep <= 0f || alpha <= 0.004f || rOuter <= rInner) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        int drawn = Math.max(1, Math.round(segments * sweep));
        float segAngle = span * sweep / drawn;
        float cos0 = Mth.cos(startAngle);
        float sin0 = Mth.sin(startAngle);
        float invDrawn = 1f / drawn;
        for (int i = 0; i < drawn; i++) {
            float a1 = startAngle + segAngle * (i + 1);
            float u0 = i * invDrawn;
            float u1 = (i + 1) * invDrawn;
            // u^1.5，用 u × √u 代替 Math.pow，后者慢一个量级
            float alpha0 = alpha * u0 * (float) Math.sqrt(u0);
            float alpha1 = alpha * u1 * (float) Math.sqrt(u1);

            float cos1 = Mth.cos(a1), sin1 = Mth.sin(a1);

            float ox0 = cx + rOuter * cos0, oz0 = cz + rOuter * sin0;
            float ox1 = cx + rOuter * cos1, oz1 = cz + rOuter * sin1;
            float ix0 = cx + rInner * cos0, iz0 = cz + rInner * sin0;
            float ix1 = cx + rInner * cos1, iz1 = cz + rInner * sin1;

            cos0 = cos1;
            sin0 = sin1;

            b.vertex(m, ox0, cy, oz0).color(r, g, bl, alpha0).endVertex();
            b.vertex(m, ox1, cy, oz1).color(r, g, bl, alpha1).endVertex();
            b.vertex(m, ix1, cy, iz1).color(r, g, bl, alpha1).endVertex();

            b.vertex(m, ox0, cy, oz0).color(r, g, bl, alpha0).endVertex();
            b.vertex(m, ix1, cy, iz1).color(r, g, bl, alpha1).endVertex();
            b.vertex(m, ix0, cy, iz0).color(r, g, bl, alpha0).endVertex();
        }
    }

    private static void line(BufferBuilder b, Matrix4f m,
                             float x1, float z1, float x2, float z2, float y,
                             double hw, float[] col, float a1, float a2) {
        if (a1 <= 0.004f && a2 <= 0.004f) {
            return;
        }
        double dx = x2 - x1, dz = z2 - z1;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0e-6) {
            return;
        }
        double nx = -dz / len * hw;
        double nz = dx / len * hw;
        float r = col[0], g = col[1], bl = col[2];
        float ax1 = (float) (x1 + nx), az1 = (float) (z1 + nz);
        float ax2 = (float) (x1 - nx), az2 = (float) (z1 - nz);
        float bx1 = (float) (x2 + nx), bz1 = (float) (z2 + nz);
        float bx2 = (float) (x2 - nx), bz2 = (float) (z2 - nz);

        b.vertex(m, ax1, y, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx1, y, bz1).color(r, g, bl, a2).endVertex();
        b.vertex(m, bx2, y, bz2).color(r, g, bl, a2).endVertex();

        b.vertex(m, ax1, y, az1).color(r, g, bl, a1).endVertex();
        b.vertex(m, bx2, y, bz2).color(r, g, bl, a2).endVertex();
        b.vertex(m, ax2, y, az2).color(r, g, bl, a1).endVertex();
    }

    // 沿世界 X、Z 各画一面，任意水平视角都看得见，省掉 billboard 计算
    private static void crossQuad(BufferBuilder b, Matrix4f m,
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

    // 四角不渐隐：一渐隐方块就糊成圆形柔光了
    private static void billboardSquare(BufferBuilder b, Matrix4f m,
                                        float cx, float cy, float cz, float size, float rot,
                                        float[] col, float alpha) {
        if (alpha <= 0.004f || size <= 1.0e-4f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float rgX = VisualBatch.rightX();
        float rgY = VisualBatch.rightY();
        float rgZ = VisualBatch.rightZ();
        float upX = VisualBatch.upX();
        float upY = VisualBatch.upY();
        float upZ = VisualBatch.upZ();

        float cosR = Mth.cos(rot) * size;
        float sinR = Mth.sin(rot) * size;
        float aU = cosR - sinR, aV = sinR + cosR;
        float bU = cosR + sinR, bV = sinR - cosR;

        float x1 = cx + rgX * aU + upX * aV, y1 = cy + rgY * aU + upY * aV, z1 = cz + rgZ * aU + upZ * aV;
        float x2 = cx + rgX * bU + upX * bV, y2 = cy + rgY * bU + upY * bV, z2 = cz + rgZ * bU + upZ * bV;
        float x3 = cx - rgX * aU - upX * aV, y3 = cy - rgY * aU - upY * aV, z3 = cz - rgZ * aU - upZ * aV;
        float x4 = cx - rgX * bU - upX * bV, y4 = cy - rgY * bU - upY * bV, z4 = cz - rgZ * bU - upZ * bV;

        b.vertex(m, x1, y1, z1).color(r, g, bl, alpha).endVertex();
        b.vertex(m, x2, y2, z2).color(r, g, bl, alpha).endVertex();
        b.vertex(m, x3, y3, z3).color(r, g, bl, alpha).endVertex();

        b.vertex(m, x1, y1, z1).color(r, g, bl, alpha).endVertex();
        b.vertex(m, x3, y3, z3).color(r, g, bl, alpha).endVertex();
        b.vertex(m, x4, y4, z4).color(r, g, bl, alpha).endVertex();
    }

    private static long seedFor(int base, int index) {
        long s = (base * 0x9E3779B97F4A7C15L) ^ ((index + 1L) * 0x85EBCA6BL);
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
