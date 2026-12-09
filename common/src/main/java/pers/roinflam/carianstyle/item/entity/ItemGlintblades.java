package pers.roinflam.carianstyle.item.entity;

import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;

import javax.annotation.Nonnull;

public class ItemGlintblades extends SwordItem {

    public ItemGlintblades(@Nonnull Tier tier, @Nonnull Properties properties) {
        super(tier, 3, -2.4F, properties);
    }
}