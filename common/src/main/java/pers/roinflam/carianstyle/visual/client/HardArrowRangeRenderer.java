package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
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
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.client.ClientTickEvent;

// 只画给持有者自己：12 格是持有者的风险，画给别人等于告诉对手站进哪里能让他多吃伤害；光环系统是所有人可见的，所以不接那套。
// 不扫实体、不按范围染色：附魔那边用 getNearbyEntities 判定，口径对不上时圈边会出现看着没进圈却已经中招。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class HardArrowRangeRenderer {

    private static final String HARD_ARROW_ID = "hard_arrow";

    // 和 EnchantmentHardArrow 里两处 getNearbyEntities(..., 12, ...) 写死的值一致，那边改了这里要跟着改
    private static final double RANGE = 12.0;

    // 读附魔要解 NBT，不能每帧读；间隔也不能太长，换上弓到圈开始展开之间要等这么久
    private static final int LEVEL_CHECK_INTERVAL_TICKS = 5;

    private static final int TRANSITION_TICKS = 8;

    private static final float TRANSITION_START_SCALE = 0.82f;

    private static final float TRANSITION_SPIN_SECTORS = 1.5f;

    private static final float Y_OFFSET = 0.03f;
    private static final float TAU = (float) (Math.PI * 2.0);

    private static final int DASH_COUNT = 32;
    private static final float DASH_FILL = 0.62f;
    private static final int DASH_SEGMENTS = 3;

    private static final float RING_HALF_WIDTH = 0.24f;
    private static final int TICK_COUNT = 12;
    private static final float TICK_LENGTH = 0.9f;
    private static final float CARDINAL_TICK_LENGTH = 1.9f;
    private static final float TICK_HALF_WIDTH = 0.1f;

    private static final float ALPHA = 0.42f;

    // 用青色是因为地形色里几乎没有青，什么地面上都分得清
    private static final int COLOR_REFERENCE = 0x5FD8E8;

    // C_ 开头的是类加载时解包好的常量数组，只读：当 VisualColor.*Into 的 dst 传进去会永久污染这个配色
    private static final float[] C_REFERENCE = VisualColor.constant(COLOR_REFERENCE);

    // 注册表在类加载时还没建好，第一次用到时再解析
    private static Enchantment hardArrow;
    private static boolean resolved;

    private static int checkCooldown;
    private static int levelCached;

    private static float transitionPrev;
    private static float transitionCur;

    private HardArrowRangeRenderer() {
    }

    // 等级重查要节流，过渡每 tick 都得走：别在节流分支里 return，不然动画跟着重查间隔一卡一卡。
    // 离开世界时清零，免得重进世界时带着半展开的圈出现。
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (mc.level == null || player == null) {
            levelCached = 0;
            checkCooldown = 0;
            transitionPrev = 0f;
            transitionCur = 0f;
            return;
        }

        if (checkCooldown > 0) {
            checkCooldown--;
        } else {
            checkCooldown = LEVEL_CHECK_INTERVAL_TICKS;
            levelCached = currentLevel(player);
        }

        transitionPrev = transitionCur;
        float target = levelCached > 0 ? 1f : 0f;
        float step = 1f / TRANSITION_TICKS;
        if (transitionCur < target) {
            transitionCur = Math.min(target, transitionCur + step);
        } else if (transitionCur > target) {
            transitionCur = Math.max(target, transitionCur - step);
        }
    }

    // 只查主手：附魔的代价只认主手，弓在副手时还画圈就是在提示一个不存在的风险
    private static int currentLevel(LocalPlayer player) {
        Enchantment ench = resolveHardArrow();
        if (ench == null) {
            return 0;
        }
        ItemStack stack = player.getMainHandItem();
        if (stack.isEmpty() || !stack.isEnchanted()) {
            return 0;
        }
        return EnchantmentHelper.getItemEnchantmentLevel(ench, stack);
    }

    private static Enchantment resolveHardArrow() {
        if (!resolved) {
            resolved = true;
            hardArrow = BuiltInRegistries.ENCHANTMENT.get(
                    new ResourceLocation(Reference.MOD_ID, HARD_ARROW_ID));
        }
        return hardArrow;
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        // 放在任何实体查询和几何计算之前，放进循环里就只省掉了绘制
        if (!VisualToggle.isEnabled(VisualEffectType.HARD_ARROW_RANGE)) {
            return;
        }
        // 判据是过渡值而不是 levelCached：收弓之后还要把收起动画播完
        if (transitionCur <= 0f && transitionPrev <= 0f) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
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
        float partial = event.getPartialTick();

        float raw = Mth.lerp(partial, transitionPrev, transitionCur);
        if (raw <= 0.002f) {
            return;
        }
        float t = easeOutCubic(raw);

        // 往共享批次写顶点的都要登记，漏了全局 crowdFactor 会偏低，别的渲染器削得不够
        VisualLod.countInstance();

        double px = Mth.lerp(partial, player.xo, player.getX());
        double py = Mth.lerp(partial, player.yo, player.getY());
        double pz = Mth.lerp(partial, player.zo, player.getZ());

        float cx = (float) (px - cam.x);
        float cy = (float) (py - cam.y) + Y_OFFSET;
        float cz = (float) (pz - cam.z);

        float alpha = ALPHA * t;
        float radius = (float) RANGE * (TRANSITION_START_SCALE
                + (1f - TRANSITION_START_SCALE) * t);
        float dashRot = (1f - t) * (TAU / DASH_COUNT) * TRANSITION_SPIN_SECTORS;

        dashedRing(builder, matrix, cx, cy, cz, radius,
                RING_HALF_WIDTH, dashRot, C_REFERENCE, alpha);

        float outerR = radius - RING_HALF_WIDTH;
        for (int i = 0; i < TICK_COUNT; i++) {
            float ang = dashRot + TAU * i / TICK_COUNT;
            float ca = Mth.cos(ang);
            float sa = Mth.sin(ang);
            boolean cardinal = (i % (TICK_COUNT / 4)) == 0;
            float len = (cardinal ? CARDINAL_TICK_LENGTH : TICK_LENGTH) * t;
            float innerR = outerR - len;
            line(builder, matrix,
                    cx + ca * outerR, cz + sa * outerR,
                    cx + ca * innerR, cz + sa * innerR,
                    cy, TICK_HALF_WIDTH, C_REFERENCE,
                    alpha * (cardinal ? 1f : 0.8f), 0f);
        }
    }

    private static float easeOutCubic(float x) {
        float inv = 1f - x;
        return 1f - inv * inv * inv;
    }

    private static void dashedRing(BufferBuilder b, Matrix4f m,
                                   float cx, float cy, float cz, float radius,
                                   float halfWidth, float rot, float[] col, float alpha) {
        if (alpha <= 0.004f || radius <= 1.0e-4f) {
            return;
        }
        float r = col[0], g = col[1], bl = col[2];
        float rInner = Math.max(0f, radius - halfWidth);
        float rOuter = radius + halfWidth;
        float sector = TAU / DASH_COUNT;
        float dashSpan = sector * DASH_FILL;

        float step = dashSpan / DASH_SEGMENTS;
        for (int d = 0; d < DASH_COUNT; d++) {
            float start = rot + sector * d;
            float cos0 = Mth.cos(start);
            float sin0 = Mth.sin(start);
            for (int s = 0; s < DASH_SEGMENTS; s++) {
                float a1 = start + step * (s + 1);
                float cos1 = Mth.cos(a1), sin1 = Mth.sin(a1);

                float ox0 = cx + rOuter * cos0, oz0 = cz + rOuter * sin0;
                float ox1 = cx + rOuter * cos1, oz1 = cz + rOuter * sin1;
                float ix0 = cx + rInner * cos0, iz0 = cz + rInner * sin0;
                float ix1 = cx + rInner * cos1, iz1 = cz + rInner * sin1;

                b.vertex(m, ox0, cy, oz0).color(r, g, bl, alpha).endVertex();
                b.vertex(m, ox1, cy, oz1).color(r, g, bl, alpha).endVertex();
                b.vertex(m, ix1, cy, iz1).color(r, g, bl, alpha).endVertex();

                b.vertex(m, ox0, cy, oz0).color(r, g, bl, alpha).endVertex();
                b.vertex(m, ix1, cy, iz1).color(r, g, bl, alpha).endVertex();
                b.vertex(m, ix0, cy, iz0).color(r, g, bl, alpha).endVertex();

                cos0 = cos1;
                sin0 = sin1;
            }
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
}
