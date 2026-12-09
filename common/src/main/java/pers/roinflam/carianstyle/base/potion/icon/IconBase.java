package pers.roinflam.carianstyle.base.potion.icon;

import javax.annotation.Nonnull;
import net.minecraft.world.effect.MobEffectCategory;
import pers.roinflam.carianstyle.base.potion.PotionBase;

public abstract class IconBase extends PotionBase {
    protected IconBase(@Nonnull MobEffectCategory category, int liquidColor) {
        super(category, liquidColor);
    }
}
