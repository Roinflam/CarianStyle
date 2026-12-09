package pers.roinflam.carianstyle.client.gui.classic;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.carianstyle.codex.CodexEntry;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

// render 只遍历可视区内的行；筛选结果在 setEntries 时算好，渲染路径里不做字符串匹配。
public final class CodexList {

    private static final int ROW_HEIGHT = 22;

    private static final int HEADER_HEIGHT = 16;

    private final List<Row> rows = new ArrayList<>();

    private String selectedId;

    private int scroll;

    private int contentHeight;

    @Nullable
    private Component emptyHint;

    private int x;
    private int y;
    private int width;
    private int height;

    public void setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        clampScroll();
    }

    public void setEntries(@Nonnull List<? extends CodexEntry> metas) {
        rows.clear();

        String lastGroup = null;
        for (CodexEntry meta : metas) {
            if (!meta.getGroupKey().equals(lastGroup)) {
                lastGroup = meta.getGroupKey();
                rows.add(Row.header(meta));
            }
            rows.add(Row.entry(meta));
        }

        contentHeight = 0;
        for (Row row : rows) {
            contentHeight += row.height();
        }

        scroll = 0;
    }

    @Nullable
    public String getSelectedId() {
        return selectedId;
    }

    public void select(@Nullable String id) {
        this.selectedId = id;
        if (id == null) {
            return;
        }
        scrollTo(id);
    }

    private void scrollTo(@Nonnull String id) {
        int offset = 0;
        for (Row row : rows) {
            if (row.meta != null && row.meta.getKey().equals(id)) {
                if (offset < scroll) {
                    scroll = offset;
                } else if (offset + ROW_HEIGHT > scroll + height) {
                    scroll = offset + ROW_HEIGHT - height;
                }
                clampScroll();
                return;
            }
            offset += row.height();
        }
    }

    public void render(@Nonnull GuiGraphics g, @Nonnull Font font, int mouseX, int mouseY) {
        UiTheme.panel(g, x, y, width, height, UiTheme.PANEL);
        UiTheme.corners(g, x, y, width, height, 8, UiTheme.ACCENT);

        boolean mouseInside = UiTheme.hit(mouseX, mouseY, x, y, width, height);

        g.enableScissor(x + 1, y + 1, x + width - 1, y + height - 1);

        int rowY = y - scroll;
        for (Row row : rows) {
            int rowHeight = row.height();

            if (rowY + rowHeight >= y && rowY <= y + height) {
                if (row.meta == null) {
                    renderHeader(g, font, row, rowY);
                } else {
                    boolean hovered = mouseInside
                            && UiTheme.hit(mouseX, mouseY, x + 1, rowY, width - 5, rowHeight);
                    renderEntry(g, font, row, rowY, hovered);
                }
            }

            rowY += rowHeight;
            if (rowY > y + height) {
                break;
            }
        }

        g.disableScissor();

        // 空列表给一句话，不然分不清是没结果、还没加载完，还是界面坏了
        if (rows.isEmpty() && emptyHint != null) {
            UiTheme.wrapped(g, font, emptyHint, x + 10, y + 12, width - 20, UiTheme.TEXT_DIM);
        }

        UiTheme.scrollbar(g, x + width - 4, y + 1, height - 2, contentHeight, scroll);
    }

    public void setEmptyHint(@Nullable Component hint) {
        this.emptyHint = hint;
    }

    private void renderHeader(@Nonnull GuiGraphics g, @Nonnull Font font,
                              @Nonnull Row row, int rowY) {
        int color = row.group.getGroupColor();
        g.fill(x + 1, rowY, x + width - 4, rowY + HEADER_HEIGHT, UiTheme.PANEL_ALT);
        g.fill(x + 1, rowY, x + 3, rowY + HEADER_HEIGHT, color);
        g.drawString(font, row.group.getGroupName(), x + 8, rowY + 4, color, false);
    }

    private void renderEntry(@Nonnull GuiGraphics g, @Nonnull Font font,
                             @Nonnull Row row, int rowY, boolean hovered) {
        CodexEntry meta = row.meta;
        boolean selected = meta.getKey().equals(selectedId);

        if (selected) {
            g.fill(x + 1, rowY, x + width - 4, rowY + ROW_HEIGHT, UiTheme.ACCENT_FILL);
            // 选中行的竖条以 2.4 秒为周期轻微呼吸：在一屏 20 行里，
            // 这是唯一还在动的元素，视线离开又回来时能立刻找回选中项
            g.fill(x + 1, rowY, x + 3, rowY + ROW_HEIGHT,
                    UiTheme.withAlpha(UiTheme.ACCENT, UiTheme.breathe(UiTheme.time(), 2.4f, 0.55f)));
        } else if (hovered) {
            // 渐变而非纯色：像一道光从左扫过这一行，不会把文字压暗
            UiTheme.gradientRow(g, x + 1, rowY, width - 5, ROW_HEIGHT, UiTheme.PANEL_HOVER);
        }

        int nameColor = selected ? UiTheme.ACCENT : (meta.isRowDimmed() ? UiTheme.TEXT_DIM : UiTheme.TEXT);
        UiTheme.trimmed(g, font, meta.getDisplayName(), x + 9, rowY + 3, width - 30, nameColor);

        // 冲突数右对齐，所有行的冲突数落在同一条竖线上，有没有、有几个扫一眼就看得出
        int subY = rowY + 13;
        String rarity = meta.getRarityName().getString();
        g.drawString(font, rarity, x + 9, subY, meta.getRarityColor(), false);

        String level = Component.translatable("carianstyle.codex.list.max_level",
                UiTheme.roman(meta.getMaxLevel())).getString();
        g.drawString(font, level, x + 9 + font.width(rarity) + 6, subY, UiTheme.OFF, false);

        // 条目自带说明时（放入物品筛选）占用冲突数的位置：
        // 那时候要回答的是「对这件东西怎么样」，全局冲突数是另一个问题
        Component note = meta.getRowNote();
        int conflicts = meta.getConflictCount();
        if (note != null) {
            String text = note.getString();
            g.drawString(font, text, x + width - 20 - font.width(text), subY, meta.getRowNoteColor(), false);
        } else if (conflicts > 0) {
            String text = Component.translatable(
                    "carianstyle.codex.list.conflicts", conflicts).getString();
            g.drawString(font, text, x + width - 20 - font.width(text), subY, UiTheme.OFF, false);
        }

        UiTheme.dot(g, x + width - 11, rowY + ROW_HEIGHT / 2, meta.getRarityColor());
    }



    @Nullable
    public String mouseClicked(double mouseX, double mouseY) {
        if (!UiTheme.hit(mouseX, mouseY, x, y, width, height)) {
            return null;
        }

        int rowY = y - scroll;
        for (Row row : rows) {
            int rowHeight = row.height();
            if (row.meta != null && UiTheme.hit(mouseX, mouseY, x + 1, rowY, width - 5, rowHeight)) {
                selectedId = row.meta.getKey();
                return selectedId;
            }
            rowY += rowHeight;
        }
        return null;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!UiTheme.hit(mouseX, mouseY, x, y, width, height)) {
            return false;
        }
        scroll -= (int) (delta * ROW_HEIGHT);
        clampScroll();
        return true;
    }

    private void clampScroll() {
        int max = Math.max(0, contentHeight - height + 2);
        if (scroll > max) {
            scroll = max;
        }
        if (scroll < 0) {
            scroll = 0;
        }
    }

    public int entryCount() {
        int count = 0;
        for (Row row : rows) {
            if (row.meta != null) {
                count++;
            }
        }
        return count;
    }

    private static final class Row {

        private final CodexEntry meta;

        // 直接存条目不存分组对象：两个标签页的分组来源不同（题材主题、所属模组），都能通过 CodexEntry 拿组名和颜色
        private final CodexEntry group;

        private Row(CodexEntry meta, CodexEntry group) {
            this.meta = meta;
            this.group = group;
        }

        static Row header(CodexEntry first) {
            return new Row(null, first);
        }

        static Row entry(CodexEntry meta) {
            return new Row(meta, null);
        }

        int height() {
            return meta == null ? HEADER_HEIGHT : ROW_HEIGHT;
        }
    }
}
