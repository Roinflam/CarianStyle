package pers.roinflam.carianstyle.client.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 描述按里面已有的标点排版，一个字不改：；分条，最外层的：前是条件、后是作用，括号里的压暗。
// 自己断行不用 Font#split：原版按宽度硬切中文，会把「180秒」劈成「18」「0秒」；数字连单位、占位符、英文单词都整体不拆。
// 括号和引号里的：不切，不然一句补充说明会从中间劈开。
public final class DescriptionText {

    public static final int FORMULA = 0;

    private static final String PLACEHOLDER =
            "\\[(?:附魔等级|等级|效果等级|冻伤等级|Level|Effect Level|Frostbite Level)\\]";

    private static final String TIMES = "\\s*[×x]\\s*";

    // 两个百分号要成对；一个有一个没有说明不是同一量纲，不代入求值
    private static final Pattern OFFSET_FORM = Pattern.compile(
            "\\(" + PLACEHOLDER + "\\s*-\\s*1\\)" + TIMES
                    + "([0-9]+(?:\\.[0-9]+)?)(%?)\\s*\\+\\s*([0-9]+(?:\\.[0-9]+)?)(%?)");

    private static final Pattern SIMPLE_FORM = Pattern.compile(
            PLACEHOLDER + TIMES + "([0-9]+(?:\\.[0-9]+)?)");

    private static final Pattern BARE = Pattern.compile(PLACEHOLDER);

    private static final Pattern NUMBER = Pattern.compile(
            "[+\\-]?[0-9]+(?:\\.[0-9]+)?(?:%|秒|格|级|层|倍|点|s(?![A-Za-z]))?");

    private static final TextColor COLOR_LEVEL = TextColor.fromRgb(0xF2E2A6);

    private static final TextColor COLOR_NUMBER = TextColor.fromRgb(0x7FE3FF);

    /** 带负号的数值：描述里写成负数的几乎都是减益（持续时间-75%、护甲-50%） */
    private static final TextColor COLOR_NEGATIVE = TextColor.fromRgb(0xFF8F9A);

    private static final TextColor COLOR_TEXT = TextColor.fromRgb(0xD3DCF5);

    private static final TextColor COLOR_CONDITION = TextColor.fromRgb(0xEEF3FF);

    private static final TextColor COLOR_ASIDE = TextColor.fromRgb(0x8E9AC0);

    private DescriptionText() {
    }

    // 已经断好行，调用方直接画，别再走 Font#split
    public static final class Line {

        private final Component text;

        private final int indent;

        // 项目符号只画在首行：一条折成三行时三行都带符号，看着像三条效果
        private final boolean blockStart;

        Line(Component text, int indent, boolean blockStart) {
            this.text = text;
            this.indent = indent;
            this.blockStart = blockStart;
        }

        @Nonnull
        public Component getText() {
            return text;
        }

        public int getIndent() {
            return indent;
        }

        public boolean isBlockStart() {
            return blockStart;
        }
    }

    @Nonnull
    public static List<Line> layout(@Nonnull String raw, int level,
                                    @Nonnull Font font, int width, int indent) {
        String text = level == FORMULA ? raw : substitute(raw, level);
        boolean evaluated = level != FORMULA;

        List<Line> lines = new ArrayList<>();
        for (String effect : splitTopLevel(text, '；')) {
            String trimmed = effect.trim();
            if (trimmed.isEmpty()) {
                continue;
            }

            List<Span> spans = tokenize(trimmed, evaluated, COLOR_TEXT);
            int colon = indexOfTopLevel(trimmed, '：');

            // 按实际宽度决定拆不拆冒号：放得下不动，放不下反正要断，就断在冒号上。
            // 按冒号后的字数判断的话，同一句「夜晚时：」有的拆有的不拆，看着像随机的。
            if (colon > 0 && totalWidth(font, spans) > width) {
                lines.addAll(wrap(font, tokenize(trimmed.substring(0, colon + 1),
                        evaluated, COLOR_CONDITION), width, 0, true));
                lines.addAll(wrap(font, tokenize(trimmed.substring(colon + 1),
                        evaluated, COLOR_TEXT), width - indent, 1, false));
            } else {
                lines.addAll(wrap(font, spans, width, 0, true));
            }
        }
        if (lines.isEmpty()) {
            lines.addAll(wrap(font, tokenize(text, evaluated, COLOR_TEXT), width, 0, true));
        }
        return lines;
    }

    private static final class Span {

        private final String text;

        private final TextColor color;

        private final boolean bold;

        Span(String text, TextColor color, boolean bold) {
            this.text = text;
            this.color = color;
            this.bold = bold;
        }

        @Nonnull
        Component toComponent() {
            Style style = Style.EMPTY.withColor(color);
            return Component.literal(text).withStyle(bold ? style.withBold(true) : style);
        }
    }

    private static int totalWidth(@Nonnull Font font, @Nonnull List<Span> spans) {
        int sum = 0;
        for (Span span : spans) {
            sum += font.width(span.toComponent());
        }
        return sum;
    }

    // tokenize 已把数字连单位、占位符各切成一段，中文逐字切，所以在片段边界断行不会劈开数字
    @Nonnull
    private static List<Line> wrap(@Nonnull Font font, @Nonnull List<Span> spans,
                                   int width, int indent, boolean blockStart) {
        List<Line> lines = new ArrayList<>();
        MutableComponent current = Component.empty();
        int used = 0;
        boolean empty = true;

        int i = 0;
        while (i < spans.size()) {
            // 首尾相接的拉丁片段（英文单词连同标点、数字）是一个词，整体放下或整体换行
            int end = i + 1;
            while (end < spans.size() && glued(spans.get(end - 1), spans.get(end))) {
                end++;
            }
            int w = 0;
            for (int k = i; k < end; k++) {
                w += font.width(spans.get(k).toComponent());
            }
            if (!empty && used + w > width) {
                lines.add(new Line(current, indent, blockStart && lines.isEmpty()));
                current = Component.empty();
                used = 0;
                empty = true;
            }
            // 行首不留空白类字符，否则每一行都会莫名缩进一格
            if (empty && end - i == 1 && spans.get(i).text.isBlank()) {
                i = end;
                continue;
            }
            for (int k = i; k < end; k++) {
                current.append(spans.get(k).toComponent());
            }
            used += w;
            empty = false;
            i = end;
        }
        if (!empty) {
            lines.add(new Line(current, indent, blockStart && lines.isEmpty()));
        }
        return lines;
    }

    private static boolean glued(@Nonnull Span before, @Nonnull Span after) {
        return !before.text.isEmpty() && !after.text.isEmpty()
                && latinLike(before.text.charAt(before.text.length() - 1))
                && latinLike(after.text.charAt(0));
    }

    // 0x2E80 以下算半角；中文、全角标点照旧逐字断
    private static boolean latinLike(char c) {
        return c < 0x2E80 && !Character.isWhitespace(c);
    }

    @Nonnull
    private static List<Span> tokenize(@Nonnull String text, boolean evaluated,
                                       @Nonnull TextColor baseColor) {
        List<Span> spans = new ArrayList<>();
        int depth = 0;
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '（' || c == '(' || c == '「') {
                depth++;
            } else if (c == '）' || c == ')' || c == '」') {
                depth = Math.max(0, depth - 1);
            }
            // 括号内是补充说明，整体压暗；里面的数字也不再高亮，
            // 否则一段本该退后的文字里又跳出几个亮色，压暗就白压了
            boolean aside = depth > 0 || c == '）' || c == ')';
            TextColor color = aside ? COLOR_ASIDE : baseColor;

            if (!evaluated) {
                Matcher ph = BARE.matcher(text);
                if (ph.find(i) && ph.start() == i) {
                    spans.add(new Span(ph.group(), COLOR_LEVEL, true));
                    i = ph.end();
                    continue;
                }
            }
            Matcher num = NUMBER.matcher(text);
            if (num.find(i) && num.start() == i) {
                spans.add(new Span(num.group(), aside ? color
                        : num.group().startsWith("-") ? COLOR_NEGATIVE : COLOR_NUMBER, false));
                i = num.end();
                continue;
            }
            spans.add(new Span(String.valueOf(c), color, false));
            i++;
        }
        return spans;
    }

    @Nonnull
    private static List<String> splitTopLevel(@Nonnull String text, char separator) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '（' || c == '(' || c == '「') {
                depth++;
            } else if (c == '）' || c == ')' || c == '」') {
                depth = Math.max(0, depth - 1);
            } else if (depth == 0 && (c == separator || c == ';')) {
                parts.add(text.substring(start, i));
                start = i + 1;
            } else if (depth == 0 && c == '.' && i + 1 < text.length() && text.charAt(i + 1) == ' ') {
                parts.add(text.substring(start, i + 1));
                start = i + 1;
            }
        }
        parts.add(text.substring(start));
        return parts;
    }

    private static int indexOfTopLevel(@Nonnull String text, char target) {
        int depth = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '（' || c == '(' || c == '「') {
                depth++;
            } else if (c == '）' || c == ')' || c == '」') {
                depth = Math.max(0, depth - 1);
            } else if (depth == 0 && (c == target || c == ':')) {
                return i;
            }
        }
        return -1;
    }

    @Nonnull
    private static String substitute(@Nonnull String raw, int level) {
        StringBuilder out = new StringBuilder(raw.length() + 16);

        Matcher m = OFFSET_FORM.matcher(raw);
        while (m.find()) {
            String unitA = m.group(2);
            String unitB = m.group(4);
            if (!unitA.equals(unitB)) {
                m.appendReplacement(out, Matcher.quoteReplacement(m.group()));
                continue;
            }
            double per = Double.parseDouble(m.group(1));
            double base = Double.parseDouble(m.group(3));
            m.appendReplacement(out,
                    Matcher.quoteReplacement(trim((level - 1) * per + base) + unitA));
        }
        m.appendTail(out);

        String stage = out.toString();
        out.setLength(0);
        m = SIMPLE_FORM.matcher(stage);
        while (m.find()) {
            double per = Double.parseDouble(m.group(1));
            m.appendReplacement(out, Matcher.quoteReplacement(trim(level * per)));
        }
        m.appendTail(out);

        return BARE.matcher(out.toString()).replaceAll(String.valueOf(level));
    }





    @Nonnull
    private static String trim(double value) {
        if (value == Math.rint(value) && !Double.isInfinite(value)) {
            return String.valueOf((long) value);
        }
        String s = String.format("%.2f", value);
        while (s.endsWith("0")) {
            s = s.substring(0, s.length() - 1);
        }
        if (s.endsWith(".")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    public static boolean isValueColor(@Nullable TextColor color) {
        return color != null && (color.equals(COLOR_LEVEL) || color.equals(COLOR_NUMBER) || color.equals(COLOR_NEGATIVE));
    }

    @Nonnull
    public static Component chipLabel(int level) {
        return level == FORMULA
                ? Component.translatable("carianstyle.codex.desc.formula")
                : Component.literal(UiTheme.roman(level));
    }
}
