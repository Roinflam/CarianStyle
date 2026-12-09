package pers.roinflam.carianstyle.enchantment;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.level.BlockEvent;

// 只用来问这一格能不能动，方块不会因为它被破坏，被取消就跳过这一格。
// 按破坏发奖励、记日志的监听判 instanceof RockBlasterProbeEvent 区分探测和真挖。
// 类名以 ProbeEvent 结尾是有意的：混合端按「BreakEvent 的子类、简单类名以 ProbeEvent 结尾」认出权限探测，
// 只问权限、不当成玩家真挖了一格，改名会让这种识别失效。
public class RockBlasterProbeEvent extends BlockEvent.BreakEvent {
    public RockBlasterProbeEvent(Level level, BlockPos pos, BlockState state, Player player) {
        super(level, pos, state, player);
    }
}
