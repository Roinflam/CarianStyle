package pers.roinflam.carianstyle.init;

import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.core.registries.Registries;
import pers.roinflam.carianstyle.CarianContent;
import pers.roinflam.carianstyle.tileentity.MoveLight;

import java.util.function.Supplier;

public class CarianStyleBlockEntities {

    public static final Supplier<BlockEntityType<MoveLight>> MOVE_LIGHT =
            CarianContent.register(Registries.BLOCK_ENTITY_TYPE, "move_light", () ->
                    BlockEntityType.Builder.of(
                            MoveLight::new,
                            CarianStyleBlocks.HIDE_LIGHT.get()
                    ).build(null)
            );
}