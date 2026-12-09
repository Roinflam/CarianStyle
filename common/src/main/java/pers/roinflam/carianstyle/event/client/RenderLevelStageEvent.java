package pers.roinflam.carianstyle.event.client;

import net.minecraft.client.Camera;
import com.mojang.blaze3d.vertex.PoseStack;
import pers.roinflam.carianstyle.bus.Event;

// 只声明三个平台都发得出的阶段，其余转成 Stage.OTHER；火焰渲染靠别的阶段关窗，所以 OTHER 也要发
// 1.20.1 Forge 在这里带着 PoseStack（含相机旋转），VisualBatch 要用
public abstract class RenderLevelStageEvent extends Event {

    public abstract Stage getStage();

    public abstract Camera getCamera();

    public abstract float getPartialTick();

    public abstract PoseStack getPoseStack();

    public enum Stage {
        AFTER_CUTOUT_BLOCKS,
        AFTER_ENTITIES,
        AFTER_TRANSLUCENT_BLOCKS,
        OTHER
    }
}
