package pers.roinflam.carianstyle.platform;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.List;
import java.util.Optional;

// 签名里全是客户端类型，只许客户端代码经 Services.client() 取；专用服上取直接抛异常，不去加载实现类。
// 按键、HUD 层在 Forge 上要等各自的注册事件，这两个事件比客户端初始化早，必须在客户端入口构造时调，事件过了再调会抛异常。
// 实体渲染器、渲染层当场登记，在客户端初始化阶段的主线程里调（Forge 上是 FMLClientSetupEvent 的 enqueueWork）。
// applyItemTransform、renderItemTooltip、renderCustomItem 在 Forge 上保留平台行为，别的模组会覆写对应的扩展方法。
public interface ClientPlatform {

    <T extends Entity> void registerEntityRenderer(EntityType<? extends T> type,
                                                   EntityRendererProvider<T> provider);

    void setBlockRenderLayer(Block block, RenderType layer);

    // 不带按键冲突上下文，Fabric 上没这个概念；Forge 实现固定用 IN_GAME
    KeyMapping registerKeyMapping(String name, int keyCode, String category);

    void registerHudAboveAll(ResourceLocation id, HudLayer layer);

    void applyItemTransform(BakedModel model, ItemDisplayContext context, PoseStack poseStack,
                            boolean leftHand);

    // 带上物品本身，别的模组改提示框外观时才认得出是哪个物品
    void renderItemTooltip(GuiGraphics graphics, Font font, List<Component> lines,
                           Optional<TooltipComponent> image, ItemStack stack, int mouseX, int mouseY);

    // 返回 true 只说明交给了某个自定义渲染器，不保证画了东西：Forge 上普通物品也有个什么都不画的渲染器。
    // 调用方要按实际收到的几何判断画没画。
    boolean renderCustomItem(ItemStack stack, ItemDisplayContext context, PoseStack poseStack,
                             MultiBufferSource buffers, int light, int overlay);

    Optional<String> modDisplayName(String namespace);

    // 1.20.1 原版没有 HUD 层接口（1.21.1 才有 LayeredDraw.Layer），自己定一个
    @FunctionalInterface
    interface HudLayer {
        void render(GuiGraphics graphics, float partialTick);
    }
}
