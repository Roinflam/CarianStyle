package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.client.RenderLevelStageEvent;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// HIGHEST 开缓冲、LOWEST 提交，各渲染器照旧用 NORMAL 订阅夹在中间；不改成由这里逐个回调，半透明叠加的绘制顺序会影响混合结果。
// GL 状态全放在 onBatchEnd 提交前设：顶点写入是纯 CPU，中间别的模组改了着色器或混合模式也不影响。
// 用私有 BufferBuilder 不用 Tesselator 单例：批次整个分发期间都开着，别的模组这时用 Tesselator 会撞上 Already building。
// 相机参数和 VisualLod.beginFrame() 都在 onBatchBegin 算一次，各渲染器直接取。
@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class VisualBatch {

    // POSITION_COLOR 每顶点 16 字节，2MB 约 13 万顶点；不够会自动扩容，这里只是免得一开始反复扩
    private static final int BUFFER_CAPACITY = 2097152;

    private static final BufferBuilder BUILDER = new BufferBuilder(BUFFER_CAPACITY);

    private static boolean building = false;

    /** 帧序号：每开启一次批次自增，供 {@link SharedEntityQuery} 判断缓存是否属于本帧 */
    private static int frameId = 0;

    @Nullable
    private static Matrix4f matrix;

    @Nullable
    private static Vec3 cameraPosition;

    private static float partialTick;

    private static float rightX;
    private static float rightY;
    private static float rightZ;
    private static float upX;
    private static float upY;
    private static float upZ;

    private VisualBatch() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBatchBegin(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            building = false;
            return;
        }

        frameId++;
        VisualLod.beginFrame();

        Camera camera = event.getCamera();
        cameraPosition = camera.getPosition();
        partialTick = event.getPartialTick();
        matrix = event.getPoseStack().last().pose();

        Vector3f up = camera.getUpVector();
        Vector3f left = camera.getLeftVector();
        rightX = -left.x();
        rightY = -left.y();
        rightZ = -left.z();
        upX = up.x();
        upY = up.y();
        upZ = up.z();

        BUILDER.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        // begin 和 end 之间不能为空，无条件先垫一个零面积、全透明的退化三角形
        emitDegenerateTriangle(BUILDER, matrix);
        building = true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBatchEnd(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        if (!building) {
            return;
        }
        building = false;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        BufferUploader.drawWithShader(BUILDER.end());

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void emitDegenerateTriangle(BufferBuilder b, Matrix4f m) {
        for (int i = 0; i < 3; i++) {
            b.vertex(m, 0f, 0f, 0f).color(0f, 0f, 0f, 0f).endVertex();
        }
    }

    @Nullable
    public static BufferBuilder builder() {
        return building ? BUILDER : null;
    }

    @Nullable
    public static Matrix4f matrix() {
        return matrix;
    }

    @Nullable
    public static Vec3 cameraPosition() {
        return cameraPosition;
    }

    public static float partialTick() {
        return partialTick;
    }

    public static int frameId() {
        return frameId;
    }

    public static float rightX() {
        return rightX;
    }

    public static float rightY() {
        return rightY;
    }

    public static float rightZ() {
        return rightZ;
    }

    public static float upX() {
        return upX;
    }

    public static float upY() {
        return upY;
    }

    public static float upZ() {
        return upZ;
    }
}
