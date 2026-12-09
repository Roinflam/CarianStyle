package pers.roinflam.carianstyle.visual.client;


// 常量色用 constant(int) 在类加载时解包一次，动态色写进调用方自己的缓冲；缓冲由各渲染器自己持有、不在这里集中给，免得跨渲染器借来存下，颜色偶尔闪错很难查。
// constant 出来的数组只读（约定 C_ 前缀），当 dst 传给 *Into 会永久污染这个配色；写进缓冲要马上用掉，不能跨调用留着。
// 两个动态色同时要用时必须用两个缓冲，比如渐变线段的起点色和终点色，共用一个整条线会变成纯色。
// lerpInto 保留 0~255 域取整，和 lerpRgb → unpack 的结果逐位相同。
public final class VisualColor {

    public static final int RGB = 3;

    private VisualColor() {
    }

    // 只在类加载时初始化常量用，渲染循环里别调；返回的数组当只读
    public static float[] constant(int color) {
        return new float[]{
                ((color >> 16) & 0xFF) / 255f,
                ((color >> 8) & 0xFF) / 255f,
                (color & 0xFF) / 255f
        };
    }

    public static void unpackInto(float[] dst, int color) {
        dst[0] = ((color >> 16) & 0xFF) / 255f;
        dst[1] = ((color >> 8) & 0xFF) / 255f;
        dst[2] = (color & 0xFF) / 255f;
    }

    public static void lerpInto(float[] dst, int from, int to, float t) {
        float u = clamp01(t);
        int fr = (from >> 16) & 0xFF, fg = (from >> 8) & 0xFF, fb = from & 0xFF;
        int tr = (to >> 16) & 0xFF, tg = (to >> 8) & 0xFF, tb = to & 0xFF;
        dst[0] = Math.round(fr + (tr - fr) * u) / 255f;
        dst[1] = Math.round(fg + (tg - fg) * u) / 255f;
        dst[2] = Math.round(fb + (tb - fb) * u) / 255f;
    }

    // dst 可以和 a 或 b 是同一个数组，各分量读完就写；常量数组不能当 dst
    public static void mixInto(float[] dst, float[] a, float[] b, float t) {
        float u = clamp01(t);
        dst[0] = a[0] + (b[0] - a[0]) * u;
        dst[1] = a[1] + (b[1] - a[1]) * u;
        dst[2] = a[2] + (b[2] - a[2]) * u;
    }

    public static void brightenInto(float[] dst, float[] src, float amount) {
        float u = clamp01(amount);
        dst[0] = src[0] + (1f - src[0]) * u;
        dst[1] = src[1] + (1f - src[1]) * u;
        dst[2] = src[2] + (1f - src[2]) * u;
    }

    public static void copyInto(float[] dst, float[] src) {
        dst[0] = src[0];
        dst[1] = src[1];
        dst[2] = src[2];
    }

    private static float clamp01(float v) {
        if (v < 0f) {
            return 0f;
        }
        return Math.min(v, 1f);
    }
}
