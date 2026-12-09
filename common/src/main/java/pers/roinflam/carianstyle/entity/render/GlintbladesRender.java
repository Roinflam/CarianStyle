package pers.roinflam.carianstyle.entity.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.entity.projectile.EntityGlintblades;

import javax.annotation.Nonnull;

// glintblades.png 的刀身沿 45° 对角线画（剑尖右上），姿态按刀身沿 +X 推导，最内层补 ZP(-tipAngle) 掰正；换素材只改 TEXTURE_TIP_ANGLE_DEG
// R = YP(yaw) · ZP(pitch) · XP(roll) · ZP(-tipAngle)，PoseStack 后调用的先作用于模型，mulPose 顺序和式子从左到右一致
// 刀身轴 d = (cos p·cos y, sin p, -cos p·sin y)，所以 pitch = atan2(dy, √(dx²+dz²))，yaw = atan2(-dz, dx)
public class GlintbladesRender extends EntityRenderer<EntityGlintblades> {

    // 素材里剑尖方向相对贴图 +X 的夹角（度，逆时针为正）：右上 45、左上 135、左下 -135、右下 -45、竖直 90；
    // 剑屁股朝着目标飞就 +180
    private static final float TEXTURE_TIP_ANGLE_DEG = 45.0f;

    private static final float APPEAR_TICKS = 5.0f;

    // item/generated 默认只挤出 1/16 格，自转到侧面太薄；1.0 为原版厚度
    private static final float Z_THICKNESS = 2.5f;

    private static final float SPIN_SPEED_BASE = 150.0f;

    private static final float SPIN_SPEED_FLYING_MULT = 1.8f;

    // 用差值再转 float：currentTimeMillis()/1000f 约 1.7e9，超出 float 精度，逐帧算出的时间一样，剑不转
    private static final long START_MILLIS = System.currentTimeMillis();

    // 碰撞箱恒为 0.75×0.75，巨剑阵 size 到 7.5，用原包围盒做视锥判定时侧对镜头会被整把裁掉
    private static final double CULL_INFLATE_FACTOR = 0.8;

    private static final Vec3 FALLBACK_DIRECTION = new Vec3(0.0, 1.0, 0.0);

    protected final Item item;
    private final ItemRenderer itemRenderer;

    private final ItemStack renderStack;

    public GlintbladesRender(@Nonnull EntityRendererProvider.Context context,
                             @Nonnull Item item) {
        super(context);
        this.item = item;
        this.itemRenderer = context.getItemRenderer();
        this.renderStack = new ItemStack(item);
    }

    @Override
    public boolean shouldRender(@Nonnull EntityGlintblades entity, @Nonnull Frustum frustum,
                                double camX, double camY, double camZ) {
        double inflate = Math.max(0.5, entity.getSize() * CULL_INFLATE_FACTOR);
        AABB box = entity.getBoundingBox().inflate(inflate);
        if (box.hasNaN() || box.getSize() == 0.0) {
            box = new AABB(entity.getX() - inflate, entity.getY() - inflate, entity.getZ() - inflate,
                    entity.getX() + inflate, entity.getY() + inflate, entity.getZ() + inflate);
        }
        return frustum.isVisible(box);
    }

    @Override
    public void render(@Nonnull EntityGlintblades entity,
                       float entityYaw,
                       float partialTicks,
                       @Nonnull PoseStack poseStack,
                       @Nonnull MultiBufferSource buffer,
                       int packedLight) {

        Vec3 dir = entity.getAimDirection(partialTicks);
        if (dir == null) {
            dir = FALLBACK_DIRECTION;
        }

        double dx = dir.x;
        double dy = dir.y;
        double dz = dir.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);

        float yawDeg = (float) Math.toDegrees(Math.atan2(-dz, dx));
        float pitchDeg = (float) Math.toDegrees(Math.atan2(dy, horizontal));
        float rollDeg = computeSpin(entity, partialTicks);

        float appear = Mth.clamp((entity.tickCount + partialTicks) / APPEAR_TICKS, 0f, 1f);
        float appearScale = easeOutCubic(appear);
        float scale = entity.getSize() * appearScale;
        if (scale <= 1.0e-4f) {
            return;
        }

        poseStack.pushPose();

        // 取 getRenderCenter 和实体插值位置之差：挂锚点的剑按释放者的插值位置现算，和实体自己按 tick 插值的坐标差一个 tick；
        // EntityRenderDispatcher 已平移到实体插值位置，补上差值才和释放者同相位。要在 scale 之前平移
        Vec3 renderCenter = entity.getRenderCenter(partialTicks);
        Vec3 rawPos = entity.getPosition(partialTicks);
        poseStack.translate(
                renderCenter.x - rawPos.x,
                renderCenter.y - rawPos.y,
                renderCenter.z - rawPos.z);
        poseStack.scale(scale, scale, scale);

        poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
        poseStack.mulPose(Axis.ZP.rotationDegrees(pitchDeg));
        poseStack.mulPose(Axis.XP.rotationDegrees(rollDeg));
        poseStack.mulPose(Axis.ZP.rotationDegrees(-TEXTURE_TIP_ANGLE_DEG));
        // 必须是最后一个变换，排在最后才是在模型空间沿贴图法线加厚，提前了会变成世界空间沿 Z 拉伸
        poseStack.scale(1f, 1f, Z_THICKNESS);

        // 用 NONE 不用 THIRD_PERSON_RIGHT_HAND：后者会套模型 display 里给手持准备的旋转平移，和这里自算的姿态叠在一起就乱了
        this.itemRenderer.renderStatic(
                this.renderStack,
                ItemDisplayContext.NONE,
                LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY,
                poseStack,
                buffer,
                entity.level(),
                entity.getId()
        );

        poseStack.popPose();

        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    // 用实体 id 错开初相位，不然一圈剑同步转，看着像一整块贴图在转
    private static float computeSpin(@Nonnull EntityGlintblades entity, float partialTicks) {
        float seconds = (System.currentTimeMillis() - START_MILLIS) / 1000f;
        float speed = spinSpeedFor(entity.getSize());
        if (entity.isShooted()) {
            speed *= SPIN_SPEED_FLYING_MULT;
        }
        return seconds * speed + entity.getId() * 47f;
    }

    // 开方衰减：线性的话 size=7.5 的巨剑只剩 1/7.5，几乎不转；开方后是 1/2.7
    private static float spinSpeedFor(float size) {
        if (size <= 1f) {
            return SPIN_SPEED_BASE;
        }
        return SPIN_SPEED_BASE / (float) Math.sqrt(size);
    }

    private static float easeOutCubic(float t) {
        float inv = 1f - t;
        return 1f - inv * inv * inv;
    }

    @Override
    @Nonnull
    public ResourceLocation getTextureLocation(@Nonnull EntityGlintblades entity) {
        // 返回值不会被用到，实际走物品模型；复用图集常量也避开了已过时的 ResourceLocation(String,String)
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
