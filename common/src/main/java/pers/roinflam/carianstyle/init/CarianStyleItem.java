package pers.roinflam.carianstyle.init;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Tiers;
import net.minecraft.core.registries.Registries;
import pers.roinflam.carianstyle.CarianContent;
import pers.roinflam.carianstyle.item.entity.ItemGlintblades;

import java.util.function.Supplier;

public class CarianStyleItem {

    public static final Supplier<ItemGlintblades> GLINTBLADES =
            CarianContent.register(Registries.ITEM, "glintblades", () ->
                    new ItemGlintblades(
                            Tiers.DIAMOND,
                            new Item.Properties()
                    )
            );
}