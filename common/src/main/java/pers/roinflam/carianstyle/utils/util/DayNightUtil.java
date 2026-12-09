package pers.roinflam.carianstyle.utils.util;

import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

import javax.annotation.Nonnull;

// 客户端直接调 isDay() 恒为白天：skyDarken 只在服务端每 tick 刷新，ClientLevel 构造时算过一次（那时世界时间还没同步）就不再更新。
// 客户端照 updateSkyBrightness() 的公式现算，服务端仍用原版字段。
public final class DayNightUtil {

    private DayNightUtil() {
    }

    public static boolean isDay(@Nonnull Level level) {
        if (!level.isClientSide) {
            return level.isDay();
        }
        if (level.dimensionType().hasFixedTime()) {
            return false;
        }
        double rain = 1.0D - (double) (level.getRainLevel(1.0F) * 5.0F) / 16.0D;
        double thunder = 1.0D - (double) (level.getThunderLevel(1.0F) * 5.0F) / 16.0D;
        double sun = 0.5D + 2.0D * Mth.clamp((double) Mth.cos(level.getTimeOfDay(1.0F) * ((float) Math.PI * 2F)), -0.25D, 0.25D);
        int skyDarken = (int) ((1.0D - sun * rain * thunder) * 11.0D);
        return skyDarken < 4;
    }
}
