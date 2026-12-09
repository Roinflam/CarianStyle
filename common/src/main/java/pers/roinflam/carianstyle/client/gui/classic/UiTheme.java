package pers.roinflam.carianstyle.client.gui.classic;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import javax.annotation.Nonnull;

// 全用 fill 拼矩形，不用原版控件和贴图：原版控件留白大，一屏塞不下分类、列表、详情和冲突跳转；
// 贴图还会被资源包换掉，界面跟着变形。
public final class UiTheme {

    public static final int SCRIM = 0xE0090806;

    public static final int PANEL = 0xFF17140F;

    public static final int PANEL_ALT = 0xFF1F1B14;

    public static final int PANEL_HOVER = 0xFF2B251A;

    public static final int BORDER = 0xFF3A3226;

    public static final int ACCENT = 0xFFD9B46A;

    public static final int ACCENT_FILL = 0x55D9B46A;

    public static final int TEXT = 0xFFE8E2D4;

    public static final int TEXT_DIM = 0xFF9C927E;

    public static final int WARN = 0xFFE0A05A;

    public static final int DANGER = 0xFFD97070;

    public static final int ON = 0xFF8FD07A;

    public static final int OFF = 0xFF6A6255;

    private UiTheme() {
    }

    public static void panel(@Nonnull GuiGraphics g, int x, int y, int width, int height, int fill) {
        g.fill(x, y, x + width, y + height, fill);
        border(g, x, y, width, height, BORDER);
    }

    public static void border(@Nonnull GuiGraphics g, int x, int y, int width, int height, int color) {
        g.fill(x, y, x + width, y + 1, color);
        g.fill(x, y + height - 1, x + width, y + height, color);
        g.fill(x, y + 1, x + 1, y + height - 1, color);
        g.fill(x + width - 1, y + 1, x + width, y + height - 1, color);
    }

    public static void divider(@Nonnull GuiGraphics g, int x, int y, int width) {
        g.fill(x, y, x + width, y + 1, BORDER);
    }

    public static void tag(@Nonnull GuiGraphics g, @Nonnull Font font,
                           @Nonnull Component text, int x, int y, int color) {
        g.fill(x, y, x + 2, y + font.lineHeight, color);
        g.drawString(font, text, x + 5, y, color, false);
    }

    public static int badge(@Nonnull GuiGraphics g, @Nonnull Font font, @Nonnull Component text,
                            int x, int y, int color, boolean hovered) {
        int textWidth = font.width(text);
        int width = textWidth + 8;
        int height = font.lineHeight + 4;
        g.fill(x, y, x + width, y + height, hovered ? PANEL_HOVER : PANEL_ALT);
        border(g, x, y, width, height, color);
        g.drawString(font, text, x + 4, y + 3, color, false);
        return width + 3;
    }

    public static void scrollbar(@Nonnull GuiGraphics g, int x, int y, int height,
                                 int contentHeight, int scroll) {
        if (contentHeight <= height) {
            return;
        }
        g.fill(x, y, x + 3, y + height, PANEL_ALT);

        int thumbHeight = Math.max(16, height * height / contentHeight);
        int maxScroll = contentHeight - height;
        int travel = height - thumbHeight;
        int thumbY = y + (maxScroll <= 0 ? 0 : (int) ((long) scroll * travel / maxScroll));

        g.fill(x, thumbY, x + 3, thumbY + thumbHeight, ACCENT);
    }

    public static int wrapped(@Nonnull GuiGraphics g, @Nonnull Font font, @Nonnull Component text,
                              int x, int y, int maxWidth, int color) {
        for (net.minecraft.util.FormattedCharSequence line : font.split(text, Math.max(1, maxWidth))) {
            g.drawString(font, line, x, y, color, false);
            y += font.lineHeight + 1;
        }
        return y;
    }

    public static void trimmed(@Nonnull GuiGraphics g, @Nonnull Font font, @Nonnull Component text,
                               int x, int y, int maxWidth, int color) {
        String raw = text.getString();
        if (font.width(raw) <= maxWidth) {
            g.drawString(font, raw, x, y, color, false);
            return;
        }
        String clipped = font.plainSubstrByWidth(raw, maxWidth - font.width("...")) + "...";
        g.drawString(font, clipped, x, y, color, false);
    }

    // 不用原版 Button：九宫格贴图跟着资源包变，旁边自绘的部分不变，放在暗褐配色里很突兀
    public static boolean button(@Nonnull GuiGraphics g, @Nonnull Font font, @Nonnull Component label,
                                 int x, int y, int width, int height,
                                 boolean enabled, int mouseX, int mouseY) {
        boolean hovered = enabled && hit(mouseX, mouseY, x, y, width, height);

        int fill = !enabled ? PANEL : (hovered ? ACCENT_FILL : PANEL_ALT);
        int edge = !enabled ? BORDER : (hovered ? ACCENT : TEXT_DIM);
        int text = !enabled ? OFF : (hovered ? ACCENT : TEXT);

        g.fill(x, y, x + width, y + height, fill);
        border(g, x, y, width, height, edge);

        int textWidth = font.width(label);
        g.drawString(font, label, x + (width - textWidth) / 2,
                y + (height - font.lineHeight) / 2 + 1, text, false);
        return hovered;
    }

    public static int sectionHeader(@Nonnull GuiGraphics g, @Nonnull Font font,
                                    @Nonnull Component title, int x, int y, int innerWidth) {
        g.fill(x, y, x + 2, y + font.lineHeight, tint);
        g.drawString(font, title, x + 6, y, tint, false);

        int lineLeft = x + 6 + font.width(title) + 6;
        int lineY = y + font.lineHeight / 2;
        if (lineLeft < x + innerWidth) {
            g.fill(lineLeft, lineY, x + innerWidth, lineY + 1, BORDER);
            // 区块分隔线的流光比顶栏那道更弱、相位错开，
            // 免得整屏的高光同步扫动像跑马灯
            sweep(g, lineLeft, lineY, x + innerWidth - lineLeft, time(), 0.35f);
        }
        return y + font.lineHeight + 5;
    }

    public static int keyValue(@Nonnull GuiGraphics g, @Nonnull Font font,
                               @Nonnull Component label, @Nonnull String value,
                               int x, int y, int innerWidth, int valueColor) {
        g.drawString(font, label, x, y, TEXT_DIM, false);
        int valueWidth = font.width(value);
        g.drawString(font, value, x + innerWidth - valueWidth, y, valueColor, false);
        return y + font.lineHeight + 3;
    }

    public static void dot(@Nonnull GuiGraphics g, int cx, int cy, int color) {
        g.fill(cx - 1, cy - 2, cx + 2, cy + 3, color);
        g.fill(cx - 2, cy - 1, cx + 3, cy + 2, color);
    }

    @Nonnull
    public static String roman(int level) {
        switch (level) {
            case 1: return "I";
            case 2: return "II";
            case 3: return "III";
            case 4: return "IV";
            case 5: return "V";
            case 6: return "VI";
            case 7: return "VII";
            case 8: return "VIII";
            case 9: return "IX";
            case 10: return "X";
            default: return String.valueOf(level);
        }
    }

    private static final int SWEEP_SEGMENTS = 24;

    // 装饰件散在好几个类里，要一起随选中附魔的稀有度变色；每帧开头由 CodexScreen 设一次，
    // 省得颜色参数从最外层一路往下传。
    private static int tint = ACCENT;

    private static float reveal = 1f;

    public static void setTint(int color) {
        tint = color;
    }

    public static void setReveal(float value) {
        reveal = Math.min(1f, Math.max(0f, value));
    }

    public static int tint() {
        return tint;
    }

    public static float time() {
        return (System.currentTimeMillis() % 600000L) / 1000f;
    }

    public static float easeOutCubic(float t) {
        float clamped = Math.min(1f, Math.max(0f, t));
        float inv = 1f - clamped;
        return 1f - inv * inv * inv;
    }

    public static float easeInCubic(float t) {
        float clamped = Math.min(1f, Math.max(0f, t));
        return clamped * clamped * clamped;
    }

    public static int withAlpha(int argb, float scale) {
        int alpha = (int) (((argb >>> 24) & 0xFF) * Math.min(1f, Math.max(0f, scale)));
        return (alpha << 24) | (argb & 0x00FFFFFF);
    }

    // 固定分 SWEEP_SEGMENTS 段画：逐像素画时一条 1000px 的线要 251 次 fill，
    // 详情页每帧两千来次，会掉帧。
    public static void sweep(@Nonnull GuiGraphics g, int x, int y, int width,
                             float time, float phase, int color) {
        if (width <= 0) {
            return;
        }
        // 用三角波而不是取模：取模会在回到起点时瞬移，三角波是来回扫
        float t = ((time / 12f) + phase) % 1f;
        float tri = t < 0.5f ? t * 2f : (1f - t) * 2f;

        int center = x + (int) (tri * width);
        int half = Math.max(16, width / 8);
        int step = Math.max(1, half * 2 / SWEEP_SEGMENTS);

        for (int i = 0; i < SWEEP_SEGMENTS; i++) {
            int sx = center - half + i * step;
            int ex = Math.min(sx + step, x + width);
            if (ex <= x || sx >= x + width) {
                continue;
            }
            float mid = (sx + ex) * 0.5f - center;
            float falloff = 1f - Math.min(1f, Math.abs(mid) / half);
            int alpha = (int) (110 * falloff * falloff);
            if (alpha <= 2) {
                continue;
            }
            g.fill(Math.max(x, sx), y, ex, y + 1, (alpha << 24) | (color & 0x00FFFFFF));
        }
    }

    public static void sweep(@Nonnull GuiGraphics g, int x, int y, int width,
                             float time, float phase) {
        sweep(g, x, y, width, time, phase, tint);
    }

    // 不用 Random：位置由下标散列和时间算出来，不用存粒子状态，帧率波动不抖，重开界面位置也连续
    public static void motes(@Nonnull GuiGraphics g, int x, int y, int width, int height,
                             float time, int count, float alpha) {
        motes(g, x, y, width, height, time, count, alpha, 1f);
    }

    public static void motes(@Nonnull GuiGraphics g, int x, int y, int width, int height,
                             float time, int count, float alpha, float speedScale) {
        if (width <= 0 || height <= 0 || alpha <= 0f) {
            return;
        }
        for (int i = 0; i < count; i++) {
            int hash = i * 1103515245 + 12345;
            int px = x + Math.floorMod(hash >> 8, Math.max(1, width));
            float speed = (6f + Math.floorMod(hash >> 3, 9)) * speedScale;
            float offset = Math.floorMod(hash >> 16, 1000) / 1000f;

            float progress = 1f - (((time * speed / height) + offset) % 1f);
            int py = y + (int) (progress * height);

            // 轻微横向漂移：完全垂直上升像雨滴倒放，加一点摆动才像悬浮的尘埃。
            // 用光点自身的散列值做相位，各飘各的，不会整片同步摆
            px += (int) (Math.sin(time * 0.6 + (hash >> 5)) * 3.0);
            if (px < x || px >= x + width) {
                continue;
            }

            // 两端淡出，避免光点在边缘凭空出现或消失
            float fade = Math.min(1f, Math.min(progress, 1f - progress) * 6f);
            int a = (int) (70 * fade * alpha);
            if (a <= 2) {
                continue;
            }
            int color = (a << 24) | (tint & 0x00FFFFFF);
            // 四分之一的光点画成 2x2，免得整片看起来像噪点
            int size = (hash & 3) == 0 ? 2 : 1;
            g.fill(px, py, px + size, py + size, color);
        }
    }

    public static void vignette(@Nonnull GuiGraphics g, int width, int height, float scale) {
        if (scale <= 0f) {
            return;
        }
        // 6 圈在暗底上看不出台阶，再多只是多 fill
        int rings = 6;
        int stepX = Math.max(1, width / (rings * 4));
        int stepY = Math.max(1, height / (rings * 4));
        for (int i = 0; i < rings; i++) {
            int inset = i;
            int alpha = (int) (26 * scale);
            if (alpha <= 0) {
                break;
            }
            int color = (alpha << 24);
            int left = inset * stepX;
            int top = inset * stepY;
            g.fill(0, top, left + stepX, height - top, color);
            g.fill(width - left - stepX, top, width, height - top, color);
            g.fill(0, top, width, top + stepY, color);
            g.fill(0, height - top - stepY, width, height, color);
        }
    }


    public static float breathe(float time, float period, float min) {
        float wave = (float) ((Math.sin(time / period * Math.PI * 2.0) + 1.0) * 0.5);
        return min + (1f - min) * wave;
    }

    public static void corners(@Nonnull GuiGraphics g, int x, int y, int width, int height,
                               int length, int color) {
        length = Math.max(1, (int) (length * reveal));
        int right = x + width;
        int bottom = y + height;

        g.fill(x, y, x + length, y + 1, color);
        g.fill(x, y, x + 1, y + length, color);

        g.fill(right - length, y, right, y + 1, color);
        g.fill(right - 1, y, right, y + length, color);

        g.fill(x, bottom - 1, x + length, bottom, color);
        g.fill(x, bottom - length, x + 1, bottom, color);

        g.fill(right - length, bottom - 1, right, bottom, color);
        g.fill(right - 1, bottom - length, right, bottom, color);
    }

    public static void gradientRow(@Nonnull GuiGraphics g, int x, int y, int width, int height,
                                   int color) {
        if (width <= 0) {
            return;
        }
        // 分 16 段近似，足够平滑又不至于画出上百个矩形
        int steps = 16;
        int step = Math.max(1, width / steps);
        for (int i = 0; i < steps; i++) {
            int sx = x + i * step;
            int ex = Math.min(x + width, sx + step);
            if (sx >= ex) {
                break;
            }
            float k = 1f - (i / (float) steps);
            g.fill(sx, y, ex, y + height, withAlpha(color, k * k));
        }
    }

    public static boolean hit(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }
}
