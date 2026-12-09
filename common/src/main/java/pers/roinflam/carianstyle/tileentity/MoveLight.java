package pers.roinflam.carianstyle.tileentity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import pers.roinflam.carianstyle.block.light.HideLight;
import pers.roinflam.carianstyle.init.CarianStyleBlockEntities;

import javax.annotation.Nonnull;

public class MoveLight extends BlockEntity {

    private int existedTick = 0;

    public MoveLight(@Nonnull BlockPos pos, @Nonnull BlockState state) {
        super(CarianStyleBlockEntities.MOVE_LIGHT.get(), pos, state);
    }

    public static void tick(@Nonnull Level level, @Nonnull BlockPos pos,
                            @Nonnull BlockState state, @Nonnull MoveLight blockEntity) {
        blockEntity.existedTick++;

        if (blockEntity.existedTick > 1) {
            if (state.getBlock() instanceof HideLight) {
                level.removeBlock(pos, false);
                level.removeBlockEntity(pos);
            }
        }
    }

    public void retime() {
        existedTick = 0;
        setChanged();
    }
}