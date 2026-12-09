package pers.roinflam.carianstyle.client.gui.classic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import pers.roinflam.carianstyle.platform.Services;

// 不做成真正的物品栏：能拖物品的得是容器界面，要服务端开菜单、要网络同步，为了看一眼能附什么不值，还多出刷物品的风险。
// 只读客户端背包、只拿副本。附不上东西的格子压暗但照样能点，玩家也许就是想确认为什么这件什么都附不上。
final class InventoryPicker {

    static final int CONSUMED = -1;

    static final int CLEAR = -2;

    static final int DISMISSED = -3;

    private static final int CELL = 18;

    private static final int PAD = 6;

    private static final int TITLE_HEIGHT = 14;

    private static final int GAP = 4;

    // 详情里的物品图标画在 z≈150 附近，fill 在 z=0，不抬高的话那些图标会从选择器底下透出来
    private static final float Z_LIFT = 200f;

    // 36 个主格 + 4 件盔甲 + 副手，下标同 Inventory#getItem
    private static final int SLOT_COUNT = 41;

    // 盔甲从头到脚排，36~39 是脚到头所以倒过来；-1 是空位，最右是副手
    private static final int[] TOP_ROW = {39, 38, 37, 36, -1, -1, -1, -1, 40};

    private boolean open;

    private int x;
    private int y;
    private int width;
    private int height;

    private final int[] clearRect = new int[4];

    private final ItemStack[] seen = new ItemStack[SLOT_COUNT];

    private final int[] usable = new int[SLOT_COUNT];

    boolean isOpen() {
        return open;
    }

    void open(int anchorX, int anchorY, int screenWidth, int screenHeight, @Nonnull Inventory inventory) {
        width = PAD * 2 + CELL * 9;
        height = PAD + TITLE_HEIGHT + CELL + GAP + CELL * 3 + GAP + CELL + PAD;
        // 右边放不下就往左挪，下边放不下就往上挪；小窗口里宁可盖住一点顶栏也不能出屏
        x = Math.max(4, Math.min(anchorX, screenWidth - width - 4));
        y = Math.max(4, Math.min(anchorY, screenHeight - height - 4));

        Arrays.fill(seen, null);
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            refreshSlot(inventory, slot);
        }
        open = true;
    }

    void close() {
        open = false;
        Arrays.fill(seen, null);
    }

    boolean contains(double mouseX, double mouseY) {
        return open && UiTheme.hit(mouseX, mouseY, x, y, width, height);
    }

    private void refreshSlot(@Nonnull Inventory inventory, int slot) {
        ItemStack stack = slot < inventory.getContainerSize() ? inventory.getItem(slot) : ItemStack.EMPTY;
        seen[slot] = stack;
        usable[slot] = stack.isEmpty() ? -1 : ItemFilter.countUsable(stack);
    }

    void render(@Nonnull GuiGraphics g, @Nonnull Font font, @Nonnull Inventory inventory,
                int mouseX, int mouseY, int currentSlot) {
        if (!open) {
            return;
        }
        g.pose().pushPose();
        g.pose().translate(0f, 0f, Z_LIFT);

        g.fill(x - 2, y - 2, x + width + 2, y + height + 2, 0x66000000);
        UiTheme.panel(g, x, y, width, height, UiTheme.PANEL);
        UiTheme.corners(g, x, y, width, height, 6, UiTheme.ACCENT);

        g.drawString(font, Component.translatable("carianstyle.codex.filter.picker_title"),
                x + PAD, y + PAD, UiTheme.ACCENT, false);

        clearRect[2] = 0;
        if (currentSlot >= 0) {
            Component clear = Component.translatable("carianstyle.codex.filter.clear");
            int w = font.width(clear) + 8;
            setClearRect(x + width - PAD - w, y + PAD - 3, w, 13);
            UiTheme.button(g, font, clear, clearRect[0], clearRect[1], clearRect[2], clearRect[3],
                    true, mouseX, mouseY);
        }

        int hoveredSlot = -1;
        int rowY = y + PAD + TITLE_HEIGHT;
        hoveredSlot = renderRow(g, font, inventory, TOP_ROW, rowY, mouseX, mouseY, currentSlot, hoveredSlot);
        rowY += CELL + GAP;
        int[] row = new int[9];
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 9; c++) {
                row[c] = 9 + r * 9 + c;
            }
            hoveredSlot = renderRow(g, font, inventory, row, rowY, mouseX, mouseY, currentSlot, hoveredSlot);
            rowY += CELL;
        }
        rowY += GAP;
        for (int c = 0; c < 9; c++) {
            row[c] = c;
        }
        hoveredSlot = renderRow(g, font, inventory, row, rowY, mouseX, mouseY, currentSlot, hoveredSlot);

        // 提示框最后画、并且仍在抬高后的深度里：它要压住选择器自己的物品图标和压暗层
        if (hoveredSlot >= 0) {
            renderTooltip(g, font, inventory.getItem(hoveredSlot), usable[hoveredSlot], mouseX, mouseY);
        }

        g.pose().popPose();
    }

    private void setClearRect(int rx, int ry, int rw, int rh) {
        clearRect[0] = rx;
        clearRect[1] = ry;
        clearRect[2] = rw;
        clearRect[3] = rh;
    }

    private int renderRow(@Nonnull GuiGraphics g, @Nonnull Font font, @Nonnull Inventory inventory,
                          @Nonnull int[] slots, int rowY, int mouseX, int mouseY,
                          int currentSlot, int hoveredSlot) {
        for (int c = 0; c < slots.length; c++) {
            int slot = slots[c];
            if (slot < 0) {
                continue;
            }
            int cellX = x + PAD + c * CELL;
            ItemStack stack = slot < inventory.getContainerSize() ? inventory.getItem(slot) : ItemStack.EMPTY;
            if (stack != seen[slot]) {
                refreshSlot(inventory, slot);
            }

            boolean hovered = UiTheme.hit(mouseX, mouseY, cellX, rowY, CELL, CELL);
            boolean current = slot == currentSlot;
            g.fill(cellX, rowY, cellX + CELL, rowY + CELL,
                    current ? UiTheme.ACCENT_FILL : (hovered && !stack.isEmpty() ? UiTheme.PANEL_HOVER : UiTheme.PANEL_ALT));
            UiTheme.border(g, cellX, rowY, CELL, CELL,
                    current ? UiTheme.ACCENT : (hovered && !stack.isEmpty() ? UiTheme.TEXT_DIM : UiTheme.BORDER));
            if (slot == inventory.selected) {
                // 手持的那一格：底边一道金线，最常见的用法就是「看看我手上这把」
                g.fill(cellX + 2, rowY + CELL - 2, cellX + CELL - 2, rowY + CELL - 1, UiTheme.ACCENT);
            }

            if (stack.isEmpty()) {
                continue;
            }
            g.renderItem(stack, cellX + 1, rowY + 1);
            g.renderItemDecorations(font, stack, cellX + 1, rowY + 1);

            if (usable[slot] == 0 && !current) {
                // 压暗层要盖住物品和数量字：两者分别画在 +150 与 +200 的深度上
                g.pose().pushPose();
                g.pose().translate(0f, 0f, 250f);
                g.fill(cellX + 1, rowY + 1, cellX + CELL - 1, rowY + CELL - 1, 0xA0100D0A);
                g.pose().popPose();
            }
            if (hovered) {
                hoveredSlot = slot;
            }
        }
        return hoveredSlot;
    }

    // 用带 ItemStack 的重载：Forge 的提示框事件和改提示框样式的模组都认这个，画出来和物品栏里看到的一样
    private static void renderTooltip(@Nonnull GuiGraphics g, @Nonnull Font font, @Nonnull ItemStack stack,
                                      int usable, int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(Minecraft.getInstance(), stack));
        Component extra = usable > 0
                ? Component.translatable("carianstyle.codex.filter.tooltip_count", usable)
                .withStyle(style -> style.withColor(UiTheme.ON & 0xFFFFFF))
                : Component.translatable("carianstyle.codex.filter.tooltip_none")
                .withStyle(style -> style.withColor(UiTheme.TEXT_DIM & 0xFFFFFF));
        lines.add(extra);
        Services.client().renderItemTooltip(g, font, lines, stack.getTooltipImage(), stack, mouseX, mouseY);
    }

    int mouseClicked(double mouseX, double mouseY, @Nonnull Inventory inventory) {
        if (!open) {
            return CONSUMED;
        }
        if (!contains(mouseX, mouseY)) {
            close();
            return DISMISSED;
        }
        if (clearRect[2] > 0 && UiTheme.hit(mouseX, mouseY, clearRect[0], clearRect[1], clearRect[2], clearRect[3])) {
            return CLEAR;
        }
        int slot = slotAt(mouseX, mouseY);
        if (slot >= 0 && slot < inventory.getContainerSize() && !inventory.getItem(slot).isEmpty()) {
            return slot;
        }
        return CONSUMED;
    }

    // 和 render 用同一套排布常量，改排布要两边一起改
    private int slotAt(double mouseX, double mouseY) {
        int col = (int) Math.floor((mouseX - (x + PAD)) / CELL);
        if (col < 0 || col >= 9) {
            return -1;
        }
        int top = y + PAD + TITLE_HEIGHT;
        if (mouseY >= top && mouseY < top + CELL) {
            return TOP_ROW[col];
        }
        int mainTop = top + CELL + GAP;
        if (mouseY >= mainTop && mouseY < mainTop + CELL * 3) {
            int r = (int) Math.floor((mouseY - mainTop) / CELL);
            return 9 + r * 9 + col;
        }
        int hotbarTop = mainTop + CELL * 3 + GAP;
        if (mouseY >= hotbarTop && mouseY < hotbarTop + CELL) {
            return col;
        }
        return -1;
    }
}
