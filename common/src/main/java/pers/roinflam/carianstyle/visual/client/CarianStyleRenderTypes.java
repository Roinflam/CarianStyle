package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

// 画到手持物品上时处在实体渲染阶段，VisualBatch 那条路用不了，只能向 MultiBufferSource 要 RenderType，原版没有无贴图顶点色、三角形、半透明、双面的现成类型。
// 用 TRIANGLES 不用 QUADS：现有几何基元都按三个顶点一个三角形写，形参放宽成 VertexConsumer 两条路就能共用。
// 继承 RenderType 只为拿到 protected 的 create 和 RenderStateShard，从不实例化。
// 不写深度，免得护膜内外层互相剔出黑边，但仍做深度测试、不穿墙；sortOnUpload 关掉，排序会打乱填充、流纹、轮廓的顺序。
public final class CarianStyleRenderTypes extends RenderType {

    public static final RenderType SHIELD_WARD = RenderType.create(
            "carianstyle_shield_ward",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.TRIANGLES,
            256,
            false,
            false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));

    private CarianStyleRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode,
                                   int bufferSize, boolean affectsCrumbling, boolean sortOnUpload,
                                   Runnable setupState, Runnable clearState) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
        throw new UnsupportedOperationException("CarianStyleRenderTypes 不应被实例化");
    }
}
