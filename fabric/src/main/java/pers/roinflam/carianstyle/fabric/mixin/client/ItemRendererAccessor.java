package pers.roinflam.carianstyle.fabric.mixin.client;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.entity.ItemRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// 盾牌这类物品的几何不在烘焙模型里，由这个渲染器现画；截取盾牌外形时物品没有单独登记的内置渲染器就退回用它。
// Forge 上经物品客户端扩展取，不用这个 accessor。
@Mixin(ItemRenderer.class)
public interface ItemRendererAccessor {

    @Accessor("blockEntityRenderer")
    BlockEntityWithoutLevelRenderer carianstyle$getBlockEntityRenderer();
}
