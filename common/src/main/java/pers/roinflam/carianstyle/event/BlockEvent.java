package pers.roinflam.carianstyle.event;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import pers.roinflam.carianstyle.bus.Event;
import pers.roinflam.carianstyle.bus.ICancellableEvent;

public abstract class BlockEvent extends Event {

    public abstract LevelAccessor getLevel();

    public abstract BlockPos getPos();

    public abstract BlockState getState();

    // destroyBlock 开头发，取消即不破坏；原版本来会拒绝的情况平台先预取消或不发
    // 碎岩连挖的权限探测也走这里，领地模组能取消
    public abstract static class BreakEvent extends BlockEvent implements ICancellableEvent {

        public abstract Player getPlayer();
    }
}
