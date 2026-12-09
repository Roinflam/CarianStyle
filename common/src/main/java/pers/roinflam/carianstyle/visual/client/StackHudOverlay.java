package pers.roinflam.carianstyle.visual.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import pers.roinflam.carianstyle.visual.CarianStyleConditionDisplay;
import pers.roinflam.carianstyle.config.ClientVisualConfig;
import pers.roinflam.carianstyle.platform.ClientPlatform;
import pers.roinflam.carianstyle.visual.CarianStyleStackDisplays;
import pers.roinflam.carianstyle.visual.StackDisplayRegistry;
import pers.roinflam.carianstyle.visual.StackHudManager;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

// 徽标的翻译组件渲染时才解析语言，缓存实例后切语言下一帧就生效，不用失效逻辑。
// 行数溢出依次缩放（到 MIN_SCALE）、多列（到 MAX_COLUMNS）、折叠成 +N；折叠丢的是末尾，靠 StackHudManager 的排序保证末尾是只显示数字的常驻状态，改一边要看另一边。
// 缩放压在 PoseStack 上不逐元素乘系数，圆角、1px 棱边依赖整数像素；缩放后布局要用 height / s。x（第几列）和 exitX（进退场）不能合成一个字段。
public final class StackHudOverlay implements ClientPlatform.HudLayer {

    public static final StackHudOverlay INSTANCE = new StackHudOverlay();

    // 翻译组件渲染时才解析语言，按 serialId 缓存实例切语言照样对；注册项就几十个，不用清
    private static final Map<Integer, Component> NAME_CACHE = new HashMap<>();

    private static final int ANCHOR_X = 6;
    private static final int ANCHOR_Y = 6;
    private static final int ROW_HEIGHT = 22;
    private static final int ROW_STRIDE = 25;
    private static final int BAR_WIDTH = 50;
    private static final int BAR_HEIGHT = 5;
    private static final int SLIDE_PX = 18;

    // GUI 缩放 3 时 0.62 相当于有效缩放 1.86，仍高于原版 GUI 缩放 2；再小文字就糊了，按像素画的细节也看不清
    private static final float MIN_SCALE = 0.62f;

    // 三列约 312 像素，1080p + GUI 缩放 3 的逻辑宽度是 640，占不到一半，不挡准星和右侧的药水图标
    private static final int MAX_COLUMNS = 3;

    // 按最宽的行估：竖条与间距 10 + 计数约 22 + 间隔 6 + 进度条 50 + 右边距 7 ≈ 95，再留点列间距。
    // 名称太长的行会略压到下一列的辉光上，多列本来是降级路径，不值得每帧量所有行的宽度。
    private static final int COLUMN_WIDTH = 104;

    private static final int OVERFLOW_ROW_HEIGHT = 13;

    private static final int OVERFLOW_ROW_WIDTH = 40;

    private static final int COL_OVERFLOW = 0x9AA4B0;

    private static final String BADGE_KEY = "carianstyle.hud.triggered";
    private static final String BADGE_FALLBACK = "已触发";

    private static final Component BADGE_LABEL =
            Component.translatableWithFallback(BADGE_KEY, BADGE_FALLBACK);

    // 常见叠层上限远低于 256；会超的只有忍耐（显示的是储存伤害，上限最大生命 × 等级 × 0.4），它只在受击时变，走回退无妨
    private static final int COUNT_LABEL_CACHE_SIZE = 256;

    // 最长冷却 6000 tick = 300 秒，留到 600 给以后更长的冷却
    private static final int SECOND_LABEL_CACHE_SIZE = 601;

    private static final int OVERFLOW_LABEL_CACHE_SIZE = 64;

    private static final Component[] COUNT_LABELS = new Component[COUNT_LABEL_CACHE_SIZE];

    private static final Component[] SECOND_LABELS = new Component[SECOND_LABEL_CACHE_SIZE];

    private static final Component[] OVERFLOW_LABELS = new Component[OVERFLOW_LABEL_CACHE_SIZE];

    static {
        for (int i = 0; i < COUNT_LABEL_CACHE_SIZE; i++) {
            COUNT_LABELS[i] = Component.literal("×" + i);
        }
        for (int i = 0; i < SECOND_LABEL_CACHE_SIZE; i++) {
            SECOND_LABELS[i] = Component.literal(i + "s");
        }
        for (int i = 0; i < OVERFLOW_LABEL_CACHE_SIZE; i++) {
            OVERFLOW_LABELS[i] = Component.literal("+" + i);
        }
    }

    // Font.drawInternal 在 alpha 字节 < 4 时会强制改成全不透明，淡出末段文字会闪一下，低于这个值直接不画；fill / fillGradient 不走字体，没这个问题。
    // 传入 ≥ 4/255 时 Math.round(alpha * 255) 一定 ≥ 4，不会走那个分支。
    private static final float MIN_TEXT_ALPHA = 4f / 255f;

    private static final float SPEED_ALPHA = 11f;
    private static final float SPEED_BAR = 9f;
    private static final float SPEED_Y = 13f;
    private static final float SPEED_X = 14f;
    private static final float SPEED_FLASH = 6f;
    // 比 SPEED_X 慢：换列横移距离长，同样的速度看着像弹出去
    private static final float SPEED_COLUMN = 9f;

    private static final int COL_TEXT = 0xFFFFFF;
    private static final int COL_WHITE = 0xFFFFFF;
    private static final int COL_BG_TOP = 0x0B0E14;
    private static final int COL_BG_BOT = 0x05070A;
    private static final int COL_BLACK = 0x000000;

    private static final int COL_EMBER_HOT = 0xFFF0A0;
    private static final int COL_EMBER_MID = 0xFF9A2B;
    private static final int COL_EMBER_DEEP = 0xE0451A;

    private static final float GLOW_BASE = 0.05f;
    private static final float GLOW_PULSE = 0.05f;
    private static final float GLINT_PERIOD = 5.5f;
    private static final float GLINT_SWEEP = 0.16f;
    private static final int GLINT_RADIUS = 5;
    private static final float GLINT_ALPHA = 0.22f;
    private static final float BAR_FLOW_SPEED = 0.5f;
    private static final int BAR_FLOW_RADIUS = 3;

    private static final int EMBER_COUNT = 8;
    private static final float HEAT_RISE_SPEED = 4.5f;
    private static final float HEAT_FALL_SPEED = 2.2f;
    private static final float EMBER_SPAWN_RATE = 13f;
    private static final float EMBER_RISE = 16f;
    private static final float EMBER_LIFE = 0.8f;
    private static final int FLAME_TONGUES = 5;

    private long lastMs = 0L;

    private final Map<Integer, Anim> anims = new HashMap<>();

    private StackHudOverlay() {
    }

    private static final class Anim {
        float barFill;
        float alpha;
        float x;
        float y;
        float exitX;
        float flash;
        float heat;
        float targetRatio;
        float targetX;
        float targetY;
        int lastCount;
        int lastMax;
        boolean cooldown;
        boolean present;
        boolean presentLastFrame; // 压住消失再出现那一帧的误闪
        boolean initialized;

        float[] emberX;
        float[] emberY;
        float[] emberVy;
        float[] emberLife;
        float[] emberSeed;
        float emberSpawnAcc;
        long rngState;
    }

    private record Layout(float scale, int rowsPerCol, int visible, int hidden) {
    }

    @Override
    public void render(GuiGraphics graphics, float partialTick) {
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) {
            return;
        }

        // 和 hideGui 一样，return 前不推进动画：重新打开时各行从当前值接着走，不会补播一段
        if (!VisualToggle.isEnabled(VisualEffectType.STACK_HUD)) {
            return;
        }

        List<StackHudManager.Entry> entries = StackHudManager.getEntries();

        long now = System.currentTimeMillis();
        float dt = (lastMs == 0L) ? 0f : Math.min(0.1f, (now - lastMs) / 1000f);
        lastMs = now;
        float time = now / 1000f;

        for (Anim a : anims.values()) {
            a.present = false;
        }

        // 要先数完：缩放取决于总行数，行位又取决于缩放，边遍历边定位算不出来
        int total = 0;
        for (StackHudManager.Entry entry : entries) {
            if (StackDisplayRegistry.getInfo(entry.serialId()) != null) {
                total++;
            }
        }
        // 配置坐标是 GUI 像素，缩放时固定锚点，窗口变小时限制到可用区域。
        int anchorX = Math.min(ClientVisualConfig.hudX, Math.max(0, width - COLUMN_WIDTH));
        int anchorY = Math.min(ClientVisualConfig.hudY, Math.max(0, height - ROW_STRIDE));
        Layout layout = computeLayout(total, width - anchorX, height - anchorY);
        int rowStride = ROW_HEIGHT + ClientVisualConfig.hudRowGap;
        int columnWidth = ClientVisualConfig.hudColumnWidth;

        // 同步目标值（entries 已由 StackHudManager 排好序，索引即显示次序）
        int index = 0;
        for (StackHudManager.Entry entry : entries) {
            StackDisplayRegistry.Info info = StackDisplayRegistry.getInfo(entry.serialId());
            if (info == null) {
                continue;
            }
            // 超出可见容量的行不标记 present，会自然淡出；它们的数量由 layout.hidden 汇总成 "+N"
            if (index >= layout.visible()) {
                index++;
                continue;
            }
            Anim a = anims.get(entry.serialId());
            if (a == null) {
                a = new Anim();
                a.exitX = -SLIDE_PX;
                anims.put(entry.serialId(), a);
            }

            int count = entry.count();
            int max = entry.max();
            boolean cooldown = entry.cooldown();
            float targetRatio;
            if (cooldown) {
                targetRatio = max > 0 ? Math.min(1f, (float) (max - count) / max) : 0f;
            } else {
                targetRatio = max > 0 ? Math.min(1f, (float) count / max) : 0f;
            }
            int column = index / layout.rowsPerCol();
            int rowInColumn = index % layout.rowsPerCol();
            float targetX = ANCHOR_X + column * columnWidth;
            float targetY = ANCHOR_Y + rowInColumn * rowStride;

            if (!a.initialized) {
                a.initialized = true;
                a.x = targetX;
                a.y = targetY;
                a.barFill = targetRatio;
                a.alpha = 0f;
                a.lastCount = count;
            }
            // 仅当上一帧就在显示列表、且确属真实增长时才触发白闪；
            // 刚（重新）出现的行这一帧只静默同步层数，避免误闪。
            if (count > a.lastCount && a.presentLastFrame) {
                a.flash = 1f;
            }
            a.lastCount = count;
            a.lastMax = max;
            a.cooldown = cooldown;
            a.targetRatio = targetRatio;
            a.targetX = targetX;
            a.targetY = targetY;
            a.present = true;
            index++;
        }

        graphics.pose().pushPose();
        graphics.pose().translate(anchorX - ANCHOR_X * layout.scale(),
                anchorY - ANCHOR_Y * layout.scale(), 0);
        graphics.pose().scale(layout.scale(), layout.scale(), 1f);
        try {
            Font font = mc.font;
            Iterator<Map.Entry<Integer, Anim>> it = anims.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Integer, Anim> e = it.next();
                int serialId = e.getKey();
                Anim a = e.getValue();

                float targetAlpha = a.present ? 1f : 0f;
                float targetExitX = a.present ? 0f : -SLIDE_PX;
                a.alpha = smooth(a.alpha, targetAlpha, SPEED_ALPHA, dt);
                a.exitX = smooth(a.exitX, targetExitX, SPEED_X, dt);
                a.barFill = smooth(a.barFill, a.targetRatio, SPEED_BAR, dt);
                a.x = smooth(a.x, a.targetX, SPEED_COLUMN, dt);
                a.y = smooth(a.y, a.targetY, SPEED_Y, dt);
                // 淡出中的行直接清掉残留闪光，不然会在淡出头几帧跟着闪一下
                a.flash = a.present ? smooth(a.flash, 0f, SPEED_FLASH, dt) : 0f;

                if (!a.present && a.alpha < 0.01f) {
                    it.remove();
                    continue;
                }

                StackDisplayRegistry.Info info = StackDisplayRegistry.getInfo(serialId);
                if (info != null) {
                    renderRow(graphics, font, Math.round(a.x + a.exitX), Math.round(a.y),
                            a, info, serialId, dt, time);
                }

                a.presentLastFrame = a.present;
            }

            if (layout.hidden() > 0) {
                int column = Math.max(0, (layout.visible() - 1) / layout.rowsPerCol());
                int rowInColumn = layout.visible() - column * layout.rowsPerCol();
                renderOverflowHint(graphics, font,
                        ANCHOR_X + column * columnWidth,
                        ANCHOR_Y + rowInColumn * rowStride,
                        layout.hidden(), time);
            }

        } finally {
            // 即使第三方字体或渲染扩展抛出异常，也不污染后续 HUD 的坐标矩阵。
            graphics.pose().popPose();
        }
    }

    // 顺序不能换：缩放和多列都不丢信息，折叠丢行；先开列的话多一两行就铺半个屏幕。
    // 缩放后逻辑坐标放大 1/s 倍，每列行数要按 height / scale 算。
    private static Layout computeLayout(int total, int width, int height) {
        int stride = ROW_HEIGHT + ClientVisualConfig.hudRowGap;
        int usableHeight = Math.max(1, height - ANCHOR_Y);
        int usableWidth = Math.max(1, width - ANCHOR_X);
        float preferred = ClientVisualConfig.hudScale;
        float minimum = Math.min(preferred, ClientVisualConfig.hudMinScale);
        float scale = preferred;
        if (ClientVisualConfig.hudAutoScale && total > 0) {
            scale = Math.max(minimum, Math.min(preferred, (float) usableHeight / (total * stride)));
        }
        // 极小窗口也必须容得下一张卡片；这是屏幕兜底，不改变用户保存的倍率。
        scale = Math.min(scale, Math.min((float) usableHeight / ROW_HEIGHT,
                (float) usableWidth / ClientVisualConfig.hudColumnWidth));
        int rowsPerCol = Math.max(1, (int) (usableHeight / scale) / stride);
        int columns = Math.max(1, Math.min(ClientVisualConfig.hudMaxColumns,
                (int) (usableWidth / scale) / ClientVisualConfig.hudColumnWidth));
        int capacity = rowsPerCol * columns;
        if (total <= capacity) {
            return new Layout(scale, rowsPerCol, total, 0);
        }
        // 给折叠提示留一个位置，容量仅一格时只显示提示，避免画到屏幕外。
        int visible = Math.max(0, capacity - 1);
        return new Layout(scale, rowsPerCol, visible, total - visible);
    }

    // 刻意比正常行矮、窄、颜色中性：它只是「还有没显示的」标记，做得一样显眼会被当成某个附魔的状态。
    // 不走 Anim，出现消失跟着行数变，卡片的滑动已经表达了。
    private static void renderOverflowHint(GuiGraphics g, Font font,
                                           int x, int y, int hidden, float time) {
        float opacity = ClientVisualConfig.hudOpacity;
        if (!ClientVisualConfig.hudDecorations) {
            time = 0f;
        }
        int right = x + OVERFLOW_ROW_WIDTH;
        int bottom = y + OVERFLOW_ROW_HEIGHT;

        float breath = 0.55f + 0.20f * (0.5f + 0.5f * Mth.sin(time * 1.8f));

        g.fillGradient(x, y, right, bottom,
                argb(COL_BG_TOP, 0.45f * opacity), argb(COL_BG_BOT, 0.55f * opacity));
        drawRoundBorder(g, x, y, right, bottom, argb(COL_OVERFLOW, 0.30f * breath * opacity));

        Component label = overflowLabel(hidden);
        int textX = x + (OVERFLOW_ROW_WIDTH - font.width(label)) / 2;
        g.drawString(font, label, textX, y + 3, argb(COL_OVERFLOW, 0.85f * breath * opacity), true);
    }

    private void renderRow(GuiGraphics g, Font font, int x, int y, Anim a,
                           StackDisplayRegistry.Info info, int serialId, float dt, float time) {
        float alpha = a.alpha * ClientVisualConfig.hudOpacity;
        boolean decorations = ClientVisualConfig.hudDecorations;
        if (!decorations) {
            // 关闭装饰时保留数值更新、进退场与进度平滑，仅清除装饰状态。
            a.flash = 0f;
            a.heat = 0f;
            time = 0f;
        }
        int accent = info.color();
        int accentBright = brighten(accent, 0.35f);
        boolean hasBar = a.lastMax > 0;
        // 冷却项不燃烧：count 是剩余 tick，count >= max 只在冷却刚开始那一下成立，会误触发；冷却结束时那行直接消失，不会停在满条
        boolean atMax = decorations && hasBar && !a.cooldown && a.lastCount >= a.lastMax;

        if (hasBar) {
            a.heat = smooth(a.heat, atMax ? 1f : 0f, atMax ? HEAT_RISE_SPEED : HEAT_FALL_SPEED, dt);
        }
        float heat = a.heat;

        Component name = NAME_CACHE.get(serialId);
        if (name == null) {
            name = Component.translatable(info.nameKey());
            NAME_CACHE.put(serialId, name);
        }
        int nameWidth = font.width(name);
        // 徽标行以 Stacks(1, 0, false) 注册，表示的是触发与否而不是层数，所以不显示 ×1
        Component countText;
        if (a.cooldown) {
            countText = cooldownLabel(a.lastCount);
        } else if (isBadgeRow(serialId)) {
            countText = BADGE_LABEL;
        } else {
            countText = countLabel(a.lastCount);
        }
        int countWidth = font.width(countText);

        int textX = x + 3 + 7;
        int line2Width = hasBar ? (countWidth + 6 + BAR_WIDTH) : countWidth;
        int contentRight = textX + Math.max(nameWidth, line2Width);
        int cardRight = contentRight + 7;
        int cardBottom = y + ROW_HEIGHT;

        float glowBreath = 0.5f + 0.5f * Mth.sin(time * 1.5f + serialId * 1.3f);
        int glowCol = heat > 0.02f ? lerpRgb(accent, COL_EMBER_MID, heat) : accent;
        float gA = (GLOW_BASE + GLOW_PULSE * glowBreath + 0.10f * heat) * alpha;
        drawHaloBorder(g, x, y, cardRight, cardBottom, 1, argb(glowCol, gA));
        drawHaloBorder(g, x, y, cardRight, cardBottom, 2, argb(glowCol, gA * 0.45f));

        int bgTop = heat > 0.02f ? lerpRgb(COL_BG_TOP, 0x1A0A04, heat * 0.7f) : lerpRgb(COL_BG_TOP, accent, 0.07f);
        g.fillGradient(x, y, cardRight, cardBottom, argb(bgTop, 0.52f * alpha), argb(COL_BG_BOT, 0.60f * alpha));

        g.fill(x + 1, cardBottom - 2, cardRight - 1, cardBottom - 1, argb(COL_BLACK, 0.28f * alpha));
        g.fill(x + 2, y + 1, cardRight - 2, y + 2, argb(brighten(accent, 0.55f), 0.16f * alpha));

        int borderColor;
        if (heat > 0.02f) {
            int hotBorder = lerpRgb(0xFF7A1E, COL_EMBER_HOT, flicker(time, serialId));
            borderColor = lerpRgb(accent, hotBorder, heat);
        } else {
            borderColor = accent;
        }
        drawRoundBorder(g, x, y, cardRight, cardBottom, argb(borderColor, (0.30f + 0.30f * heat) * alpha));

        float glintCycle = frac((time + serialId * 0.61f) / GLINT_PERIOD);
        // 仅对仍在显示的行做扫光；淡出中的行不再扫光，避免消失瞬间又掠过一道高光。
        if (decorations && a.present && glintCycle < GLINT_SWEEP) {
            renderGlint(g, x, y + 1, cardRight, cardBottom - 1, glintCycle / GLINT_SWEEP, accent, alpha);
        }

        if (a.flash > 0.01f) {
            int flashCol = atMax ? lerpRgb(COL_WHITE, 0xFFB347, 0.55f) : COL_WHITE;
            g.fill(x, y, cardRight, cardBottom, argb(flashCol, 0.14f * a.flash * alpha));
        }

        float stripBreath = 0.75f + 0.25f * (0.5f + 0.5f * Mth.sin(time * 2f + serialId));
        int sTop = brighten(accent, 0.30f);
        int sBot = darken(accent, 0.15f);
        if (heat > 0.02f) {
            sTop = lerpRgb(sTop, COL_EMBER_HOT, heat * 0.85f);
            sBot = lerpRgb(sBot, COL_EMBER_DEEP, heat * 0.85f);
        }
        g.fillGradient(x + 1, y + 2, x + 3, cardBottom - 2,
                argb(sTop, stripBreath * (0.9f + 0.1f * a.flash) * alpha), argb(sBot, stripBreath * 0.8f * alpha));

        // 低 alpha 的文字会被原版强制全亮，见 MIN_TEXT_ALPHA
        if (alpha >= MIN_TEXT_ALPHA) {
            g.drawString(font, name, textX, y + 3, argb(COL_TEXT, alpha), true);
        }

        int line2Y = y + 12;
        int numColor;
        if (atMax) {
            int hotNum = lerpRgb(0xFFD27A, COL_WHITE, 0.30f + 0.40f * flicker(time, serialId * 0.7f));
            numColor = lerpRgb(hotNum, COL_WHITE, a.flash);
        } else {
            numColor = lerpRgb(accentBright, COL_WHITE, a.flash);
        }
        float scale = 1f + 0.30f * a.flash + 0.06f * heat * (0.5f + 0.5f * Mth.sin(time * 6f));
        if (alpha >= MIN_TEXT_ALPHA) {
            drawScaledString(g, font, countText, textX, line2Y, argb(numColor, alpha), scale);
        }

        if (hasBar) {
            int barX = textX + countWidth + 6;
            int barY = line2Y + 1;
            int fillW = Math.round(BAR_WIDTH * a.barFill);

            g.fillGradient(barX, barY, barX + BAR_WIDTH, barY + BAR_HEIGHT,
                    argb(0x05070A, 0.9f * alpha), argb(0x10141A, 0.9f * alpha));
            drawBorder(g, barX, barY, barX + BAR_WIDTH, barY + BAR_HEIGHT,
                    argb(lerpRgb(accent, COL_EMBER_DEEP, heat), 0.30f * alpha));

            if (fillW > 0) {
                if (heat > 0.02f) {
                    float fl = flicker(time, serialId * 1.3f);
                    int hotTop = lerpRgb(0xFFC23A, COL_EMBER_HOT, 0.4f + 0.6f * fl);
                    int hotBot = lerpRgb(COL_EMBER_DEEP, COL_EMBER_MID, fl);
                    g.fillGradient(barX, barY, barX + fillW, barY + BAR_HEIGHT,
                            argb(hotTop, 0.95f * alpha), argb(hotBot, 0.95f * alpha));
                    float sweep = frac(time * 0.8f + serialId * 0.3f);
                    int hot = barX + Math.round(sweep * fillW);
                    g.fill(Math.max(barX, hot - 1), barY, Math.min(barX + fillW, hot + 2), barY + BAR_HEIGHT,
                            argb(COL_EMBER_HOT, 0.50f * fl * alpha));
                } else {
                    g.fillGradient(barX, barY, barX + fillW, barY + BAR_HEIGHT,
                            argb(accentBright, 0.95f * alpha), argb(accent, 0.95f * alpha));
                    g.fill(barX, barY, barX + fillW, barY + 1, argb(COL_WHITE, 0.28f * alpha));
                    if (decorations) {
                        renderBarFlow(g, barX, barY, fillW, time, serialId, alpha);
                    }
                }
                if (fillW >= 2) {
                    g.fill(barX + fillW - 2, barY, barX + fillW, barY + BAR_HEIGHT, argb(COL_WHITE, 0.70f * alpha));
                }
            }

            if (heat > 0.02f) {
                renderFlameTongues(g, barX, barY, fillW, alpha, time, heat);
                stepEmbers(a, dt, fillW);
                renderEmbers(g, a, barX, barY, alpha);
            }
        }
    }

    private static void renderGlint(GuiGraphics g, int x0, int y0, int x1, int y1,
                                    float p, int accent, float alpha) {
        int w = x1 - x0;
        float center = x0 - GLINT_RADIUS + p * (w + 2 * GLINT_RADIUS);
        int lo = Math.max(x0, Math.round(center - GLINT_RADIUS));
        int hi = Math.min(x1, Math.round(center + GLINT_RADIUS + 1));
        int glintCol = lerpRgb(accent, COL_WHITE, 0.7f);
        for (int cx = lo; cx < hi; cx++) {
            float d = (cx + 0.5f - center) / GLINT_RADIUS;
            float inten = 1f - d * d;
            if (inten <= 0f) {
                continue;
            }
            g.fill(cx, y0, cx + 1, y1, argb(glintCol, inten * GLINT_ALPHA * alpha));
        }
    }

    private static void renderBarFlow(GuiGraphics g, int barX, int barY, int fillW,
                                      float time, int serialId, float alpha) {
        if (fillW < 2) {
            return;
        }
        float flow = frac(time * BAR_FLOW_SPEED + serialId * 0.27f);
        float center = barX + flow * fillW;
        int lo = Math.max(barX, Math.round(center - BAR_FLOW_RADIUS));
        int hi = Math.min(barX + fillW, Math.round(center + BAR_FLOW_RADIUS + 1));
        for (int cx = lo; cx < hi; cx++) {
            float d = (cx + 0.5f - center) / BAR_FLOW_RADIUS;
            float inten = 1f - d * d;
            if (inten > 0f) {
                g.fill(cx, barY, cx + 1, barY + BAR_HEIGHT, argb(COL_WHITE, inten * 0.35f * alpha));
            }
        }
    }

    private static void renderFlameTongues(GuiGraphics g, int barX, int barY, int fillW,
                                           float alpha, float time, float heat) {
        if (fillW < 2) {
            return;
        }
        for (int i = 0; i < FLAME_TONGUES; i++) {
            float fh = flicker(time + i * 0.6f, i * 2.1f);
            int th = Math.round((2f + 6f * fh) * heat);
            if (th <= 0) {
                continue;
            }
            int tx = barX + Math.round((i + 0.5f) / FLAME_TONGUES * fillW);
            int top = lerpRgb(COL_EMBER_MID, COL_EMBER_HOT, fh);
            g.fillGradient(tx, barY - th, tx + 1, barY, argb(top, 0f), argb(top, 0.55f * heat * alpha));
        }
    }

    private static void stepEmbers(Anim a, float dt, int fillW) {
        ensureEmberArrays(a);
        for (int i = 0; i < EMBER_COUNT; i++) {
            if (a.emberLife[i] > 0f) {
                a.emberLife[i] -= dt / EMBER_LIFE;
                a.emberY[i] += a.emberVy[i] * dt;
                a.emberX[i] += Mth.sin((a.emberY[i] + a.emberSeed[i]) * 0.5f) * 4f * dt;
            }
        }
        a.emberSpawnAcc += EMBER_SPAWN_RATE * a.heat * dt;
        int guard = 0;
        while (a.emberSpawnAcc >= 1f && guard++ < EMBER_COUNT) {
            a.emberSpawnAcc -= 1f;
            spawnEmber(a, fillW);
        }
        if (a.emberSpawnAcc > 2f) {
            a.emberSpawnAcc = 2f; // 防止长帧后一次性爆量
        }
    }

    private static void spawnEmber(Anim a, int fillW) {
        int slot = -1;
        for (int i = 0; i < EMBER_COUNT; i++) {
            if (a.emberLife[i] <= 0f) {
                slot = i;
                break;
            }
        }
        if (slot < 0) {
            return;
        }
        int span = Math.max(2, fillW);
        a.emberX[slot] = rngFloat(a) * span;
        a.emberY[slot] = 0f;
        a.emberVy[slot] = EMBER_RISE * (0.65f + 0.7f * rngFloat(a));
        a.emberLife[slot] = 1f;
        a.emberSeed[slot] = rngFloat(a) * 6.2832f;
    }

    private static void renderEmbers(GuiGraphics g, Anim a, int barX, int barY, float alpha) {
        if (a.emberLife == null) {
            return;
        }
        for (int i = 0; i < EMBER_COUNT; i++) {
            float life = a.emberLife[i];
            if (life <= 0f) {
                continue;
            }
            int col;
            if (life > 0.66f) {
                col = lerpRgb(COL_EMBER_MID, COL_EMBER_HOT, (life - 0.66f) / 0.34f);
            } else if (life > 0.33f) {
                col = lerpRgb(COL_EMBER_DEEP, COL_EMBER_MID, (life - 0.33f) / 0.33f);
            } else {
                col = COL_EMBER_DEEP;
            }
            float ea = life * life * alpha * a.heat;
            int size = life > 0.6f ? 2 : 1;
            int xi = barX + Math.round(a.emberX[i]);
            int yi = barY - Math.round(a.emberY[i]);
            g.fill(xi, yi, xi + size, yi + size, argb(col, ea));
            if (size == 2) {
                g.fill(xi, yi, xi + 1, yi + 1, argb(COL_EMBER_HOT, ea * 0.9f));
            }
        }
    }

    private static void ensureEmberArrays(Anim a) {
        if (a.emberLife == null) {
            a.emberX = new float[EMBER_COUNT];
            a.emberY = new float[EMBER_COUNT];
            a.emberVy = new float[EMBER_COUNT];
            a.emberLife = new float[EMBER_COUNT];
            a.emberSeed = new float[EMBER_COUNT];
        }
    }

    private static float smooth(float value, float target, float speed, float dt) {
        if (dt <= 0f) {
            return value;
        }
        float t = 1f - (float) Math.exp(-dt * speed);
        return value + (target - value) * t;
    }

    private static float flicker(float t, float seed) {
        float v = Mth.sin(t * 11f + seed) * 0.5f
                + Mth.sin(t * 19f + seed * 1.7f) * 0.3f
                + Mth.sin(t * 37f + seed * 2.3f) * 0.2f;
        return 0.5f + 0.5f * v;
    }

    private static float frac(float x) {
        return x - (float) Math.floor(x);
    }

    private static float rngFloat(Anim a) {
        long s = a.rngState == 0L ? 0x9E3779B97F4A7C15L : a.rngState;
        s ^= s << 13;
        s ^= s >>> 7;
        s ^= s << 17;
        a.rngState = s;
        return ((s >>> 40) & 0xFFFFFFL) / (float) 0x1000000;
    }

    private static boolean isBadgeRow(int serialId) {
        return serialId == CarianStyleStackDisplays.BLOOD_RESONANCE
                || serialId == CarianStyleStackDisplays.MOON_RESONANCE
                || serialId == CarianStyleConditionDisplay.STEALTH_ACTIVE;
    }

    private static Component countLabel(int count) {
        if (count >= 0 && count < COUNT_LABEL_CACHE_SIZE) {
            return COUNT_LABELS[count];
        }
        return Component.literal("×" + count);
    }

    private static Component cooldownLabel(int remainingTicks) {
        int seconds = Math.max(1, (int) Math.ceil(remainingTicks / 20.0));
        if (seconds < SECOND_LABEL_CACHE_SIZE) {
            return SECOND_LABELS[seconds];
        }
        return Component.literal(seconds + "s");
    }

    private static Component overflowLabel(int hidden) {
        if (hidden >= 0 && hidden < OVERFLOW_LABEL_CACHE_SIZE) {
            return OVERFLOW_LABELS[hidden];
        }
        return Component.literal("+" + hidden);
    }

    private static void drawScaledString(GuiGraphics g, Font font, Component text,
                                         int x, int y, int color, float scale) {
        if (scale <= 1.001f) {
            g.drawString(font, text, x, y, color, true);
            return;
        }
        float w = font.width(text);
        float h = font.lineHeight;
        g.pose().pushPose();
        g.pose().translate(x + w / 2f, y + h / 2f, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, text, Math.round(-w / 2f), Math.round(-h / 2f), color, true);
        g.pose().popPose();
    }

    private static void drawBorder(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        g.fill(x0, y0, x1, y0 + 1, color);
        g.fill(x0, y1 - 1, x1, y1, color);
        g.fill(x0, y0, x0 + 1, y1, color);
        g.fill(x1 - 1, y0, x1, y1, color);
    }

    private static void drawRoundBorder(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        g.fill(x0 + 1, y0, x1 - 1, y0 + 1, color);
        g.fill(x0 + 1, y1 - 1, x1 - 1, y1, color);
        g.fill(x0, y0 + 1, x0 + 1, y1 - 1, color);
        g.fill(x1 - 1, y0 + 1, x1, y1 - 1, color);
    }

    private static void drawHaloBorder(GuiGraphics g, int x0, int y0, int x1, int y1, int inset, int color) {
        int gx0 = x0 - inset, gy0 = y0 - inset, gx1 = x1 + inset, gy1 = y1 + inset;
        g.fill(gx0 + 1, gy0, gx1 - 1, gy0 + 1, color);
        g.fill(gx0 + 1, gy1 - 1, gx1 - 1, gy1, color);
        g.fill(gx0, gy0 + 1, gx0 + 1, gy1 - 1, color);
        g.fill(gx1 - 1, gy0 + 1, gx1, gy1 - 1, color);
    }

    private static int argb(int rgb, float alpha) {
        int a = Math.round(clamp01(alpha) * 255f);
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    private static int lerpRgb(int from, int to, float t) {
        t = clamp01(t);
        int fr = (from >> 16) & 0xFF, fg = (from >> 8) & 0xFF, fb = from & 0xFF;
        int tr = (to >> 16) & 0xFF, tg = (to >> 8) & 0xFF, tb = to & 0xFF;
        int r = Math.round(fr + (tr - fr) * t);
        int gg = Math.round(fg + (tg - fg) * t);
        int b = Math.round(fb + (tb - fb) * t);
        return (r << 16) | (gg << 8) | b;
    }

    private static int brighten(int rgb, float f) {
        return lerpRgb(rgb, COL_WHITE, f);
    }

    private static int darken(int rgb, float f) {
        return lerpRgb(rgb, COL_BLACK, f);
    }

    private static float clamp01(float v) {
        if (v < 0f) {
            return 0f;
        }
        return Math.min(v, 1f);
    }
}
