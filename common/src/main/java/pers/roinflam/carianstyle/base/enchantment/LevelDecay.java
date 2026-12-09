package pers.roinflam.carianstyle.base.enchantment;

import net.minecraft.world.item.enchantment.Enchantment;
import pers.roinflam.carianstyle.utils.util.LogUtil;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// 两点之间对实际生效等级插值，不对百分比插值：每个点的生效等级不比前一个低，整条曲线就单调不降；配反了的点抬平到前一个点。
// 超过最后一个点按最后一段的斜率继续涨，斜率为 0 就是封顶。保证 T ≤ 结果 ≤ 原等级，上限 1 级的衰减后仍 ≥ 1。
// 默认按倍数：按实际等级写的话 10 级一律折成 9 级，上限越低的附魔削得越少；按倍数各档削弱幅度一致。
// 配置是 COMMON，不同步给客户端：百科、提示框、HUD 读的是客户端本地配置，两端要用同一份。
public final class LevelDecay {

    public static final List<String> DEFAULT_CURVE = List.of(
            "2:90", "4:75", "6:65", "10:50", "15:40", "20:33", "40:20");

    private static volatile boolean enabled = false;
    private static volatile boolean byMultiple = true;
    private static volatile boolean showInName = true;
    private static volatile int fixedThreshold = 0;
    private static volatile int maxLevel = 0;
    /** 升序排好的曲线点，[i][0] 倍数或等级、[i][1] 百分比（0~1） */
    private static volatile double[][] points = new double[0][];

    private LevelDecay() {
    }

    public static void bake(boolean enable, int threshold, boolean multiple, int cap,
                            @Nonnull List<? extends String> curve, boolean showName) {
        List<double[]> parsed = new ArrayList<>();
        for (String raw : curve) {
            double[] point = parsePoint(raw);
            if (point == null) {
                LogUtil.warn("卡利亚式附魔 - 高等级衰减曲线里有一项看不懂，已跳过：\"%s\"（写法：倍数或等级:百分比，例如 10:50）", raw);
                continue;
            }
            parsed.add(point);
        }
        parsed.sort((a, b) -> Double.compare(a[0], b[0]));

        List<double[]> dedup = new ArrayList<>();
        for (double[] p : parsed) {
            if (!dedup.isEmpty() && dedup.get(dedup.size() - 1)[0] == p[0]) {
                dedup.set(dedup.size() - 1, p);
            } else {
                dedup.add(p);
            }
        }

        // 只在配置层面检查一次「后一个点的生效等级比前一个点低」，阈值不同的附魔在 compute 里还会再抬平
        double prev = 0;
        for (double[] p : dedup) {
            double eff = p[0] * p[1];
            if (eff < prev) {
                LogUtil.warn("卡利亚式附魔 - 高等级衰减曲线 %s 那一点折算后（%.1f）比前一个点（%.1f）低，"
                        + "已按前一个点处理，否则多一级反而变弱", trim(p[0]), eff, prev);
            }
            prev = Math.max(prev, eff);
        }

        points = dedup.toArray(new double[0][]);
        fixedThreshold = Math.max(0, threshold);
        byMultiple = multiple;
        maxLevel = Math.max(0, cap);
        showInName = showName;
        enabled = enable;
    }

    private static String trim(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    private static double[] parsePoint(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim().replace('：', ':').replace('=', ':').replace("%", "")
                .replace("倍", "").replace("x", "").replace("X", "");
        int sep = s.indexOf(':');
        if (sep <= 0) {
            return null;
        }
        try {
            double level = Double.parseDouble(s.substring(0, sep).trim());
            double percent = Double.parseDouble(s.substring(sep + 1).trim().toLowerCase(Locale.ROOT));
            if (!(level > 0) || Double.isInfinite(level) || !(percent > 0) || percent > 100) {
                return null;
            }
            return new double[]{level, percent / 100.0};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static boolean showInName() {
        return enabled && showInName;
    }

    public static int threshold(Enchantment enchantment) {
        return fixedThreshold > 0 ? fixedThreshold : Math.max(1, enchantment.getMaxLevel());
    }

    public static int apply(Enchantment enchantment, int level) {
        if (!enabled || !(enchantment instanceof EnchantmentBase)) {
            return level;
        }
        int threshold = threshold(enchantment);
        return compute(level, threshold, byMultiple ? threshold : 1, points, maxLevel);
    }

    // scale：曲线点的横坐标乘上它才是实际等级，按倍数写时是阈值，按等级写时是 1
    static int compute(int level, int threshold, double scale, double[][] curve, int cap) {
        if (level <= threshold) {
            return level;
        }
        double prevLevel = threshold;
        double prevEff = threshold;
        double slope = -1;
        for (double[] p : curve) {
            double at = p[0] * scale;
            if (at <= threshold) {
                continue;
            }
            double eff = Math.max(prevEff, at * p[1]);
            if (level <= at) {
                double v = prevEff + (eff - prevEff) * (level - prevLevel) / (at - prevLevel);
                return clamp(v, threshold, level, cap);
            }
            slope = (eff - prevEff) / (at - prevLevel);
            prevLevel = at;
            prevEff = eff;
        }
        if (slope < 0) {
            return clamp(level, threshold, level, cap);
        }
        return clamp(prevEff + slope * (level - prevLevel), threshold, level, cap);
    }

    private static int clamp(double v, int threshold, int level, int cap) {
        int r = (int) Math.min(Math.round(v), level);
        r = Math.max(r, threshold);
        if (cap > 0) {
            r = Math.min(r, Math.max(cap, 1));
        }
        return r;
    }
}
