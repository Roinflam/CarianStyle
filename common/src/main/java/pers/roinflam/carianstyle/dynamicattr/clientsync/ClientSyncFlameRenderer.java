package pers.roinflam.carianstyle.dynamicattr.clientsync;

import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.client.RenderHandEvent;
import pers.roinflam.carianstyle.event.client.RenderLevelStageEvent;
import pers.roinflam.carianstyle.event.client.RenderLivingEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.slf4j.Logger;
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;
import pers.roinflam.carianstyle.utils.Reference;
import pers.roinflam.carianstyle.visual.client.VisualLod;
import pers.roinflam.carianstyle.config.ClientVisualConfig;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 只在主世界实体渲染里画：残影粒子、GUI 实体预览也会触发 RenderLivingEvent.Post，往别人包装的缓冲写顶点会报 Not filled all elements。
// inMainEntityPass 窗口挡残影和 GUI 预览；不是主缓冲就改写主缓冲（Oculus 每次都包一层，跳过就永远不画）。火焰不见先查这两处。
// 实例数不能在绘制时 countInstance：实体渲染早于 VisualBatch 的 beginFrame，会被清零，攒到 AFTER_TRANSLUCENT_BLOCKS 再补报。
// 白焰（序列号 2）第一人称不画，免得黑焰仪式常亮挡视野；黑焰刀刃共用这个序列号，被打的人第一人称也看不到，接受。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public class ClientSyncFlameRenderer {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final float FLICKER_AMPLITUDE = 0.08F;
    private static final float FLICKER_SPEED = 0.60F;

    // 和其余世界渲染器同取 48；原版本来就有视锥和渲染距离裁剪，这里主要是给 VisualLod#detail 一个距离上界
    private static final double CULL = 48.0;

    private static final double CULL_SQR = CULL * CULL;

    private static final float FLAME_LAYER_STEP = 0.45F;

    private static final float FLAME_LAYER_SHRINK = 0.9F;

    private static final float FLAME_LAYER_Z_ADVANCE = 0.03F;

    // 留得很保守：火焰总共才 5 层左右，砍到 2 层就看得出是几片分离的贴图，省下的几个顶点不值
    private static final float FLAME_STEP_DETAIL_FLOOR = 0.55F;

    // 兜住世界渲染被异常中断、pendingInstances 没清零的情况；256 远大于合理的同屏着火实体数
    private static final int MAX_REPORT_PER_FRAME = 256;

    // 不取 1：材质图集重载这类偶发异常不该让火焰永久消失，真正不兼容的话几帧内就会打满
    private static final int MAX_RENDER_FAILURES = 8;

    // 不能在绘制时直接 countInstance：实体渲染早于 VisualBatch.onBatchBegin，计数会被 beginFrame 当场清零，
    // 所以先攒着，由 onRenderLevelStage 补报。
    private static int pendingInstances = 0;

    // AFTER_CUTOUT_BLOCKS 开窗、其余阶段一律关窗：实体渲染循环正好夹在 AFTER_CUTOUT_BLOCKS 和 AFTER_ENTITIES 之间；
    // 某帧中断没关上的话，下一帧的 AFTER_SKY 也会关掉。
    private static boolean inMainEntityPass = false;

    private static int renderFailures = 0;

    private static boolean renderDisabled = false;

    private static class FlameConfig {
        final int serialNumber;
        final ResourceLocation layer0;
        final ResourceLocation layer1;

        final boolean renderInFirstPerson;

        FlameConfig(int serialNumber, String layer0, String layer1) {
            this(serialNumber, layer0, layer1, true);
        }

        FlameConfig(int serialNumber, String layer0, String layer1, boolean renderInFirstPerson) {
            this.serialNumber = serialNumber;
            this.layer0 = new ResourceLocation(layer0);
            this.layer1 = new ResourceLocation(layer1);
            this.renderInFirstPerson = renderInFirstPerson;
        }
    }

    private static final FlameConfig[] FLAME_CONFIGS = {
            new FlameConfig(1,
                    Reference.MOD_ID + ":block/crimson_flame_layer_0",
                    Reference.MOD_ID + ":block/crimson_flame_layer_1"),

            // 第一人称不画：黑焰仪式会持续刷新这团火，贴在镜头前一直挡视野
            new FlameConfig(2,
                    Reference.MOD_ID + ":block/white_flame_layer_0",
                    Reference.MOD_ID + ":block/white_flame_layer_1",
                    false),

            new FlameConfig(3,
                    Reference.MOD_ID + ":block/yellow_flame_layer_0",
                    Reference.MOD_ID + ":block/yellow_flame_layer_1")
    };

    // 补报放在 AFTER_TRANSLUCENT_BLOCKS、默认 NORMAL 优先级，正好夹在 VisualBatch 的 onBatchBegin（HIGHEST，会 beginFrame 复位计数）
    // 和 onBatchEnd（LOWEST）之间，才计入本帧。
    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage stage = event.getStage();

        if (stage == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) {
            inMainEntityPass = true;
            return;
        }

        // 只在 AFTER_ENTITIES 关的话，某帧中断后窗口会一直开着
        inMainEntityPass = false;

        if (stage != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        int n = pendingInstances;
        pendingInstances = 0;
        if (n <= 0) {
            return;
        }
        if (n > MAX_REPORT_PER_FRAME) {
            n = MAX_REPORT_PER_FRAME;
        }
        for (int i = 0; i < n; i++) {
            VisualLod.countInstance();
        }
    }

    @SubscribeEvent
    public static void onRenderLiving(@Nonnull RenderLivingEvent.Post<?, ?> event) {
        if (renderDisabled || !ClientVisualConfig.enabled || !ClientVisualConfig.flamesEnabled) {
            return;
        }
        // 粒子阶段的残影重渲染、GUI 里的实体预览都落在窗口外
        if (!inMainEntityPass) {
            return;
        }
        // Oculus 会在 EntityRenderDispatcher 里把缓冲包一层（不开光影也包），按身份比对就永远画不出来；
        // 已经在主实体渲染窗口内，直接写主缓冲，顶点格式由请求的 RenderType 决定，不会落进格式不匹配的 consumer。
        MultiBufferSource bufferSource = event.getMultiBufferSource();
        if (!isMainBufferSource(bufferSource)) {
            Minecraft main = Minecraft.getInstance();
            if (main.renderBuffers() == null) {
                return;
            }
            bufferSource = main.renderBuffers().bufferSource();
        }

        LivingEntity entity = event.getEntity();
        int entityId = entity.getId();
        float partialTick = event.getPartialTick();

        for (FlameConfig config : FLAME_CONFIGS) {
            if (ClientSyncEffectManager.shouldRenderEffect(config.serialNumber, entityId)) {
                // 相机不可用时按满细节、不裁剪，宁可多画也不能漏画
                float detail = 1f;
                Minecraft mc = Minecraft.getInstance();
                if (mc.getEntityRenderDispatcher().camera != null) {
                    Vec3 cam = mc.getEntityRenderDispatcher().camera.getPosition();
                    double ex = Mth.lerp((double) partialTick, entity.xo, entity.getX());
                    double ey = Mth.lerp((double) partialTick, entity.yo, entity.getY());
                    double ez = Mth.lerp((double) partialTick, entity.zo, entity.getZ());
                    double dx = ex - cam.x;
                    double dy = ey - cam.y;
                    double dz = ez - cam.z;
                    double distSqr = dx * dx + dy * dy + dz * dz;
                    if (distSqr > CULL_SQR) {
                        // 太远的连实例也不登记，对同屏拥挤度没有贡献
                        break;
                    }
                    detail = VisualLod.detail(distSqr);
                }

                // 不能在这里直接 countInstance，会被 beginFrame 清零
                pendingInstances++;

                renderFlameGuarded(
                        entity,
                        event.getPoseStack(),
                        bufferSource,
                        config.layer0,
                        config.layer1,
                        partialTick,
                        detail
                );
                break;
            }
        }
    }

    // 主 bufferSource 是 RenderBuffers 持有的字段，整个生命周期是同一个对象，直接比引用
    private static boolean isMainBufferSource(@Nullable MultiBufferSource source) {
        if (source == null) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.renderBuffers() == null) {
            return false;
        }
        return source == mc.renderBuffers().bufferSource();
    }

    // 不是一次异常就停用：材质图集重载这类偶发异常不该让火焰永久消失；
    // 这是每帧每实体都走的热路径，只有第一次打完整堆栈，之后静默计数，免得日志刷屏把游戏卡死。
    private static void renderFlameGuarded(@Nonnull Entity entity,
                                           @Nonnull PoseStack poseStack,
                                           @Nonnull MultiBufferSource bufferSource,
                                           @Nonnull ResourceLocation layer0Texture,
                                           @Nonnull ResourceLocation layer1Texture,
                                           float partialTick,
                                           float detail) {
        try {
            renderEntityOnFire(entity, poseStack, bufferSource,
                    layer0Texture, layer1Texture, partialTick, detail);
        } catch (Exception | LinkageError e) {
            renderFailures++;
            if (renderFailures == 1) {
                LOGGER.error("[CarianStyle] 自定义火焰渲染失败，已记录本次堆栈；"
                        + "后续失败将静默计数，累计 {} 次后停用该效果。", MAX_RENDER_FAILURES, e);
            }
            if (renderFailures >= MAX_RENDER_FAILURES) {
                renderDisabled = true;
                LOGGER.error("[CarianStyle] 自定义火焰渲染累计失败 {} 次，已停用（重启游戏后恢复）。"
                        + "通常意味着有其它模组在实体渲染流程中做了本模组未预期的重入渲染。",
                        MAX_RENDER_FAILURES);
            }
        }
    }

    // 不做 LOD、不登记实例：第一人称火焰距离恒为 0，又和第三人称的自身火焰是同一个实体，登记会重复计数。
    // 不查窗口：renderItemInHand 在 renderLevel 全部阶段之后，窗口必然是关的。
    @SubscribeEvent
    public static void onRenderHand(@Nonnull RenderHandEvent event) {
        if (renderDisabled || !ClientVisualConfig.enabled || !ClientVisualConfig.flamesEnabled) {
            return;
        }
        MultiBufferSource bufferSource = event.getMultiBufferSource();
        if (!isMainBufferSource(bufferSource)) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }

        int playerId = minecraft.player.getId();
        float time = minecraft.player.tickCount + event.getPartialTick();

        for (FlameConfig config : FLAME_CONFIGS) {
            if (ClientSyncEffectManager.shouldRenderEffect(config.serialNumber, playerId)) {
                // 用 break 不用 continue：第三人称那边是命中第一个就 break，往下找替补会出现第三人称白焰、第一人称黄焰
                if (!config.renderInFirstPerson || !ClientVisualConfig.firstPersonFlames) {
                    break;
                }
                try {
                    renderFireInFirstPerson(
                            config.layer1,
                            event.getPoseStack(),
                            bufferSource,
                            time
                    );
                } catch (Exception | LinkageError e) {
                    // 与第三人称共用同一套熔断计数（同源问题不该被拆成两份统计）
                    renderFailures++;
                    if (renderFailures == 1) {
                        LOGGER.error("[CarianStyle] 第一人称火焰渲染失败，已记录本次堆栈；"
                                + "后续失败将静默计数，累计 {} 次后停用该效果。", MAX_RENDER_FAILURES, e);
                    }
                    if (renderFailures >= MAX_RENDER_FAILURES) {
                        renderDisabled = true;
                        LOGGER.error("[CarianStyle] 自定义火焰渲染累计失败 {} 次，已停用（重启游戏后恢复）。",
                                MAX_RENDER_FAILURES);
                    }
                }
                break;
            }
        }
    }

    // detail 只改分层步长，火焰总高度不变；横向收缩和纵深推进按 pow(0.9, step/0.45)、0.03 × step/0.45 同比换算，
    // 轮廓和满细节时接近。
    private static void renderEntityOnFire(@Nonnull Entity entity,
                                           @Nonnull PoseStack poseStack,
                                           @Nonnull MultiBufferSource bufferSource,
                                           @Nonnull ResourceLocation layer0Texture,
                                           @Nonnull ResourceLocation layer1Texture,
                                           float partialTick,
                                           float detail) {
        Minecraft minecraft = Minecraft.getInstance();

        TextureAtlasSprite fireLayer0 = minecraft.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(layer0Texture);
        TextureAtlasSprite fireLayer1 = minecraft.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(layer1Texture);

        float time = entity.tickCount + partialTick;
        // 每个实体使用独立相位，使多个火焰的亮度闪烁不完全同步
        float phase = entity.getId() * 0.6F;

        poseStack.pushPose();

        float scale = entity.getBbWidth() * 1.4F;
        poseStack.scale(scale, scale, scale);

        float startHeight = entity.getBbHeight() / scale;

        poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(
                -minecraft.getEntityRenderDispatcher().camera.getYRot()));

        poseStack.translate(0.0F, 0.0F, -0.3F + (float) ((int) startHeight) * 0.02F);

        float renderX = 0.5F;
        float renderY = 0.0F;
        float renderZ = 0.0F;
        float height = startHeight;
        int stage = 0;

        float step = FLAME_LAYER_STEP / Math.max(FLAME_STEP_DETAIL_FLOOR, detail);
        float stepRatio = step / FLAME_LAYER_STEP;
        float shrink = (float) Math.pow(FLAME_LAYER_SHRINK, stepRatio);
        float zAdvance = FLAME_LAYER_Z_ADVANCE * stepRatio;

        // cutout 的 alpha 测试是二值的，火焰完全不透明；BLOCK 顶点格式没有 overlay，写顶点不调 overlayCoords
        VertexConsumer builder = bufferSource.getBuffer(RenderType.cutout());

        Matrix4f matrix4f = poseStack.last().pose();
        Matrix3f matrix3f = poseStack.last().normal();

        while (height > 0.0F) {
            TextureAtlasSprite sprite = (stage % 2 == 0) ? fireLayer0 : fireLayer1;

            float minU = sprite.getU0();
            float minV = sprite.getV0();
            float maxU = sprite.getU1();
            float maxV = sprite.getV1();

            if (stage / 2 % 2 == 0) {
                float temp = maxU;
                maxU = minU;
                minU = temp;
            }

            float flicker = (1.0F - FLICKER_AMPLITUDE) + FLICKER_AMPLITUDE
                    * Mth.sin(time * FLICKER_SPEED + stage * 0.7F + phase);
            int rgb = clampColor((int) (255.0F * flicker));

            float left = -renderX;
            float right = renderX;
            float bottomY = -renderY;
            float topY = 1.4F - renderY;

            builder.vertex(matrix4f, right, bottomY, renderZ)
                    .color(rgb, rgb, rgb, 255)
                    .uv(maxU, maxV)
                    .uv2(240, 240)
                    .normal(matrix3f, 0.0F, 1.0F, 0.0F)
                    .endVertex();

            builder.vertex(matrix4f, left, bottomY, renderZ)
                    .color(rgb, rgb, rgb, 255)
                    .uv(minU, maxV)
                    .uv2(240, 240)
                    .normal(matrix3f, 0.0F, 1.0F, 0.0F)
                    .endVertex();

            builder.vertex(matrix4f, left, topY, renderZ)
                    .color(rgb, rgb, rgb, 255)
                    .uv(minU, minV)
                    .uv2(240, 240)
                    .normal(matrix3f, 0.0F, 1.0F, 0.0F)
                    .endVertex();

            builder.vertex(matrix4f, right, topY, renderZ)
                    .color(rgb, rgb, rgb, 255)
                    .uv(maxU, minV)
                    .uv2(240, 240)
                    .normal(matrix3f, 0.0F, 1.0F, 0.0F)
                    .endVertex();

            height -= step;
            renderY -= step;
            renderX *= shrink;
            renderZ += zAdvance;
            stage++;
        }

        poseStack.popPose();
    }

    private static void renderFireInFirstPerson(@Nonnull ResourceLocation textureLocation,
                                                @Nonnull PoseStack poseStack,
                                                @Nonnull MultiBufferSource bufferSource,
                                                float time) {
        Minecraft minecraft = Minecraft.getInstance();

        TextureAtlasSprite sprite = minecraft.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(textureLocation);

        float minU = sprite.getU0();
        float maxU = sprite.getU1();
        float minV = sprite.getV0();
        float maxV = sprite.getV1();

        VertexConsumer builder = bufferSource.getBuffer(RenderType.cutout());

        for (int i = 0; i < 2; i++) {
            float sidePhase = i * 2.5F;

            poseStack.pushPose();
            poseStack.translate(ClientVisualConfig.firstPersonFlameX, ClientVisualConfig.firstPersonFlameY, 0f);
            poseStack.scale(ClientVisualConfig.firstPersonFlameScale,
                    ClientVisualConfig.firstPersonFlameScale, 1f);
            poseStack.translate((float) (-(i * 2 - 1)) * 0.24F, -0.3F, 0.0F);
            poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees((float) (i * 2 - 1) * 10.0F));

            Matrix4f matrix4f = poseStack.last().pose();
            Matrix3f matrix3f = poseStack.last().normal();

            float flicker = (1.0F - FLICKER_AMPLITUDE) + FLICKER_AMPLITUDE
                    * Mth.sin(time * FLICKER_SPEED + sidePhase);
            int rgb = clampColor((int) (255.0F * flicker));

            builder.vertex(matrix4f, -0.5F, -0.5F, -0.5F)
                    .color(rgb, rgb, rgb, 255)
                    .uv(maxU, maxV)
                    .uv2(240, 240)
                    .normal(matrix3f, 0.0F, 1.0F, 0.0F)
                    .endVertex();

            builder.vertex(matrix4f, 0.5F, -0.5F, -0.5F)
                    .color(rgb, rgb, rgb, 255)
                    .uv(minU, maxV)
                    .uv2(240, 240)
                    .normal(matrix3f, 0.0F, 1.0F, 0.0F)
                    .endVertex();

            builder.vertex(matrix4f, 0.5F, 0.5F, -0.5F)
                    .color(rgb, rgb, rgb, 255)
                    .uv(minU, minV)
                    .uv2(240, 240)
                    .normal(matrix3f, 0.0F, 1.0F, 0.0F)
                    .endVertex();

            builder.vertex(matrix4f, -0.5F, 0.5F, -0.5F)
                    .color(rgb, rgb, rgb, 255)
                    .uv(maxU, minV)
                    .uv2(240, 240)
                    .normal(matrix3f, 0.0F, 1.0F, 0.0F)
                    .endVertex();

            poseStack.popPose();
        }
    }

    private static int clampColor(int value) {
        if (value < 0) {
            return 0;
        }
        return Math.min(value, 255);
    }
}
