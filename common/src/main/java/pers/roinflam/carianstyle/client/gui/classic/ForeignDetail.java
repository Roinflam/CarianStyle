package pers.roinflam.carianstyle.client.gui.classic;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.enchantment.Enchantment;
import pers.roinflam.carianstyle.client.codex.EnchantmentCodex;
import pers.roinflam.carianstyle.codex.EnchantmentSlots;
import pers.roinflam.carianstyle.codex.EnchantmentMeta;
import pers.roinflam.carianstyle.client.codex.ForeignCodex;
import pers.roinflam.carianstyle.codex.ItemCategoryNamer;
import pers.roinflam.carianstyle.client.codex.ModNames;
import pers.roinflam.carianstyle.client.codex.ForeignMeta;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// 没复用 CodexDetail：本模组的详情有题材主题、可调数值、宝藏归因、整类互斥折叠，外部附魔一概没有，
// 合在一起到处是 isForeign 分支。
public final class ForeignDetail {

    private static final int PADDING = 10;

    private ForeignMeta meta;

    @Nullable
    private ItemFilter filter;

    private int scroll;

    private int contentHeight;

    private final List<HitBox> hits = new ArrayList<>();

    // MAX_VALUE 表示跟着各自的最高级，和本模组那边同一套语义
    private static int viewLevel = Integer.MAX_VALUE;

    // 元素是 {x, y, w, h, level}
    private final List<int[]> levelHits = new ArrayList<>();

    private String layoutKey;

    private List<DescriptionText.Line> layoutCache = Collections.emptyList();

    private int x;
    private int y;
    private int width;
    private int height;

    public void setFilter(@Nullable ItemFilter filter) {
        this.filter = filter;
    }

    public void setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public void setMeta(@Nullable ForeignMeta meta) {
        this.meta = meta;
        this.scroll = 0;
    }

    public void render(@Nonnull GuiGraphics g, @Nonnull Font font, int mouseX, int mouseY) {
        UiTheme.panel(g, x, y, width, height, UiTheme.PANEL);
        UiTheme.corners(g, x, y, width, height, 8, UiTheme.tint());
        hits.clear();
        levelHits.clear();

        if (meta == null) {
            Component hint = Component.translatable("carianstyle.codex.detail.empty");
            int textWidth = font.width(hint);
            g.drawString(font, hint, x + (width - textWidth) / 2, y + height / 2 - 4,
                    UiTheme.TEXT_DIM, false);
            contentHeight = 0;
            return;
        }

        int innerWidth = width - PADDING * 2 - 6;
        g.enableScissor(x + 1, y + 1, x + width - 1, y + height - 1);

        int cursorY = y + PADDING - scroll;
        cursorY = renderTitle(g, font, cursorY, innerWidth);
        cursorY = DetailSections.fitCard(g, font, filter, meta.getEnchantment(),
                x + PADDING, cursorY, innerWidth);
        cursorY = renderDescription(g, font, cursorY, innerWidth);
        cursorY = renderBasics(g, font, cursorY, innerWidth);
        cursorY = renderItems(g, font, cursorY, innerWidth);
        cursorY = renderAcquisition(g, font, cursorY, innerWidth);
        cursorY = renderEnchantingData(g, font, cursorY, innerWidth);
        cursorY = renderConflicts(g, font, cursorY, innerWidth, mouseX, mouseY);

        g.disableScissor();

        contentHeight = cursorY - (y + PADDING - scroll) + PADDING;
        // 内容变矮时（放入物品的结论卡片消失、换成更短的卡片）把滚动收回来，
        // 否则底部会空出一截，滚动条的滑块还会画到面板外面。只收不放：变高不会越界
        int maxScroll = Math.max(0, contentHeight - height + PADDING);
        if (scroll > maxScroll) {
            scroll = maxScroll;
        }
        UiTheme.scrollbar(g, x + width - 4, y + 1, height - 2, contentHeight, scroll);
    }

    private int renderTitle(@Nonnull GuiGraphics g, @Nonnull Font font, int cursorY, int innerWidth) {
        int left = x + PADDING;

        g.drawString(font, meta.getDisplayName(), left, cursorY, UiTheme.tint(), false);
        DetailSections.idChip(g, font, meta.getKey(), left, cursorY, innerWidth,
                left + font.width(meta.getDisplayName()) + 16);
        cursorY += font.lineHeight + 8;

        int badgeX = left;
        badgeX += UiTheme.badge(g, font, meta.getGroupName(), badgeX, cursorY,
                meta.getGroupColor(), false);
        badgeX += UiTheme.badge(g, font, meta.getRarityName(), badgeX, cursorY,
                meta.getRarityColor(), false);

        Enchantment enchantment = meta.getEnchantment();
        if (enchantment.isTreasureOnly()) {
            badgeX += UiTheme.badge(g, font, Component.translatable("carianstyle.codex.badge.treasure"),
                    badgeX, cursorY, UiTheme.WARN, false);
        }
        if (enchantment.isCurse()) {
            UiTheme.badge(g, font, Component.translatable("carianstyle.codex.badge.curse"),
                    badgeX, cursorY, UiTheme.DANGER, false);
        }
        cursorY += font.lineHeight + 12;

        UiTheme.divider(g, left, cursorY, innerWidth);
        return cursorY + 9;
    }

    // 描述和本模组走同一套排版，不少模组的写法和本模组一样。
    // 没写描述时给灰字说明，留白会被当成百科没加载出来。
    private int renderDescription(@Nonnull GuiGraphics g, @Nonnull Font font,
                                  int cursorY, int innerWidth) {
        int left = x + PADDING;
        int bulletIndent = 9;

        if (!meta.hasDescription()) {
            // 两行都要折行：提示里嵌了一条完整的语言键，很容易超出面板宽度，直接 drawString 会被切在面板外
            cursorY = UiTheme.wrapped(g, font,
                    Component.translatable("carianstyle.codex.foreign.no_description"),
                    left, cursorY, innerWidth, UiTheme.OFF);
            cursorY += 2;
            cursorY = UiTheme.wrapped(g, font,
                    Component.translatable("carianstyle.codex.foreign.desc_hint",
                            meta.getPreferredDescKey()),
                    left, cursorY, innerWidth, UiTheme.OFF);
            return cursorY + 8;
        }

        int level = clampViewLevel();

        // 只有描述里真的带占位符时才显示等级条。
        // 没有可变量的描述摆一排等级按钮，点了什么都不变，纯属噪音
        if (meta.hasFormatArgs() && meta.getMaxLevel() > 1) {
            int chipX = left;
            int chipH = font.lineHeight + 4;
            for (int lv = 1; lv <= meta.getMaxLevel(); lv++) {
                Component label = Component.literal(UiTheme.roman(lv));
                int chipW = font.width(label) + 8;
                if (chipX + chipW > left + innerWidth) {
                    chipX = left;
                    cursorY += chipH + 3;
                }
                boolean active = lv == level;
                g.fill(chipX, cursorY, chipX + chipW, cursorY + chipH,
                        active ? UiTheme.ACCENT_FILL : UiTheme.PANEL_ALT);
                UiTheme.border(g, chipX, cursorY, chipW, chipH,
                        active ? UiTheme.ACCENT : UiTheme.BORDER);
                g.drawString(font, label, chipX + 4, cursorY + 3,
                        active ? UiTheme.ACCENT : UiTheme.TEXT_DIM, false);
                levelHits.add(new int[]{chipX, cursorY, chipW, chipH, lv});
                chipX += chipW + 3;
            }
            cursorY += chipH + 7;
        }

        String key = meta.getKey() + '#' + level + '#' + innerWidth;
        if (!key.equals(layoutKey)) {
            layoutKey = key;
            // 外部附魔没有 [附魔等级] 这套占位符约定，一律按公式档排版；
            // 它们的 %1$s 已经在 getDescription(level) 里填好了
            layoutCache = DescriptionText.layout(meta.getDescription(level).getString(),
                    DescriptionText.FORMULA, font, innerWidth - bulletIndent, bulletIndent);
        }
        for (DescriptionText.Line line : layoutCache) {
            int indent = bulletIndent + (line.getIndent() == 0 ? 0 : bulletIndent);
            if (line.isBlockStart()) {
                g.fill(left + 1, cursorY + 3, left + 4, cursorY + 6, UiTheme.ACCENT);
            }
            g.drawString(font, line.getText(), left + indent, cursorY, UiTheme.TEXT, false);
            cursorY += font.lineHeight + 2;
        }

        if (meta.isDescriptionSupplied()) {
            cursorY += 2;
            cursorY = UiTheme.wrapped(g, font,
                    Component.translatable("carianstyle.codex.foreign.desc_by_us"),
                    left + bulletIndent, cursorY, innerWidth - bulletIndent, UiTheme.OFF);
        }
        return cursorY + 8;
    }

    private int clampViewLevel() {
        return Math.max(1, Math.min(viewLevel, meta.getMaxLevel()));
    }

    private int renderBasics(@Nonnull GuiGraphics g, @Nonnull Font font,
                             int cursorY, int innerWidth) {
        int left = x + PADDING;
        cursorY = UiTheme.sectionHeader(g, font,
                Component.translatable("carianstyle.codex.section.basics"), left, cursorY, innerWidth);

        // 「可交易」「可被发现」回答的是怎么拿到，放在获取方式里，不在这里重复
        String levels = meta.getMinLevel() == meta.getMaxLevel()
                ? UiTheme.roman(meta.getMaxLevel())
                : UiTheme.roman(meta.getMinLevel()) + " ~ " + UiTheme.roman(meta.getMaxLevel());
        cursorY = UiTheme.keyValue(g, font,
                Component.translatable("carianstyle.codex.field.max_level"),
                levels + " (" + meta.getMaxLevel() + ")", left, cursorY, innerWidth, UiTheme.TEXT);

        // 生效槽位靠反射读取，拿不到就整行略过——纯展示信息，缺了不影响任何玩法
        List<EquipmentSlot> slots = EnchantmentSlots.of(meta.getEnchantment());
        if (!slots.isEmpty()) {
            StringBuilder slotText = new StringBuilder();
            for (int i = 0; i < slots.size(); i++) {
                if (i > 0) {
                    slotText.append("  ");
                }
                slotText.append(Component.translatable(
                        "carianstyle.codex.slot." + slots.get(i).getName()).getString());
            }
            cursorY = UiTheme.keyValue(g, font,
                    Component.translatable("carianstyle.codex.field.slots"),
                    slotText.toString(), left, cursorY, innerWidth, UiTheme.TEXT);
        }

        return cursorY + 8;
    }

    // 外部附魔没有注解，种类名靠 ItemCategoryNamer 从实测结果反推
    private int renderItems(@Nonnull GuiGraphics g, @Nonnull Font font,
                            int cursorY, int innerWidth) {
        return DetailSections.itemTypes(g, font,
                ItemCategoryNamer.describe(meta.getApplicableItems()),
                meta.getApplicableItems(), x + PADDING, cursorY, innerWidth);
    }

    // 外部附魔没有本模组的配置开关，获取途径只看原版附魔台和村民交易实际读的四个标志：
    // isTreasureOnly、isDiscoverable、isTradeable、isCurse。
    private int renderAcquisition(@Nonnull GuiGraphics g, @Nonnull Font font,
                                  int cursorY, int innerWidth) {
        int left = x + PADDING;
        cursorY = UiTheme.sectionHeader(g, font,
                Component.translatable("carianstyle.codex.section.acquisition"),
                left, cursorY, innerWidth);

        Enchantment enchantment = meta.getEnchantment();

        if (!enchantment.isDiscoverable()) {
            // 这一条排最前：不可被发现意味着上面所有途径都无从谈起
            cursorY = bullet(g, font,
                    Component.translatable("carianstyle.codex.acquire.not_discoverable"),
                    left, cursorY, innerWidth, UiTheme.WARN);
        } else if (enchantment.isTreasureOnly()) {
            cursorY = bullet(g, font, Component.translatable("carianstyle.codex.acquire.treasure"),
                    left, cursorY, innerWidth, UiTheme.WARN);
            cursorY = bullet(g, font, Component.translatable("carianstyle.codex.acquire.loot"),
                    left, cursorY, innerWidth, UiTheme.TEXT);
        } else {
            cursorY = bullet(g, font, Component.translatable("carianstyle.codex.acquire.table"),
                    left, cursorY, innerWidth, UiTheme.ON);
            cursorY = bullet(g, font, Component.translatable("carianstyle.codex.acquire.loot"),
                    left, cursorY, innerWidth, UiTheme.TEXT);
        }

        cursorY = bullet(g, font, Component.translatable(enchantment.isTradeable()
                        ? "carianstyle.codex.acquire.villager"
                        : "carianstyle.codex.acquire.no_villager"),
                left, cursorY, innerWidth,
                enchantment.isTradeable() ? UiTheme.TEXT : UiTheme.OFF);

        if (enchantment.isCurse()) {
            cursorY = bullet(g, font, Component.translatable("carianstyle.codex.acquire.curse"),
                    left, cursorY, innerWidth, UiTheme.DANGER);
        }

        return cursorY + 8;
    }

    private int renderEnchantingData(@Nonnull GuiGraphics g, @Nonnull Font font,
                                     int cursorY, int innerWidth) {
        int left = x + PADDING;
        cursorY = UiTheme.sectionHeader(g, font,
                Component.translatable("carianstyle.codex.section.enchanting"),
                left, cursorY, innerWidth);

        cursorY = UiTheme.keyValue(g, font,
                Component.translatable("carianstyle.codex.field.weight"),
                String.valueOf(meta.getWeight()), left, cursorY, innerWidth, UiTheme.TEXT);

        Enchantment enchantment = meta.getEnchantment();
        int minCost = enchantment.getMinCost(enchantment.getMinLevel());
        int maxCost = enchantment.getMinCost(enchantment.getMaxLevel());
        cursorY = UiTheme.keyValue(g, font,
                Component.translatable("carianstyle.codex.field.cost"),
                minCost == maxCost ? String.valueOf(minCost) : minCost + " ~ " + maxCost,
                left, cursorY, innerWidth, UiTheme.TEXT);

        return cursorY + 8;
    }

    private int bullet(@Nonnull GuiGraphics g, @Nonnull Font font, @Nonnull Component text,
                       int left, int cursorY, int innerWidth, int color) {
        g.drawString(font, "\u2022", left + 1, cursorY, color, false);
        for (net.minecraft.util.FormattedCharSequence line : font.split(text, innerWidth - 10)) {
            g.drawString(font, line, left + 9, cursorY, color, false);
            cursorY += font.lineHeight + 1;
        }
        return cursorY + 1;
    }

    private int renderConflicts(@Nonnull GuiGraphics g, @Nonnull Font font, int cursorY,
                                int innerWidth, int mouseX, int mouseY) {
        int left = x + PADDING;
        cursorY = UiTheme.sectionHeader(g, font,
                Component.translatable("carianstyle.codex.section.conflicts"),
                left, cursorY, innerWidth);

        List<String> foreign = meta.getForeignConflicts();
        List<String> carian = meta.getCarianConflicts();
        if (foreign.isEmpty() && carian.isEmpty()) {
            return UiTheme.wrapped(g, font,
                    Component.translatable("carianstyle.codex.conflicts.none"),
                    left, cursorY, innerWidth, UiTheme.TEXT_DIM) + 8;
        }

        int badgeX = left;
        int badgeY = cursorY;
        int badgeHeight = font.lineHeight + 4;

        // 与「附魔百科」页同一条规则：原版最前，其余按模组显示名，同模组内按附魔名
        List<String> sortedForeign = new ArrayList<>(foreign);
        sortedForeign.sort((a, b) -> {
            ForeignMeta ma = ForeignCodex.get(a);
            ForeignMeta mb = ForeignCodex.get(b);
            if (ma == null || mb == null) {
                return 0;
            }
            int byMod = ModNames.compare(ma.getRegistryName().getNamespace(),
                    mb.getRegistryName().getNamespace());
            if (byMod != 0) {
                return byMod;
            }
            return ma.getDisplayName().getString().compareTo(mb.getDisplayName().getString());
        });

        for (String other : sortedForeign) {
            ForeignMeta target = ForeignCodex.get(other);
            if (target == null) {
                continue;
            }
            int[] pos = placeBadge(g, font, target.getDisplayName(), left, innerWidth,
                    badgeX, badgeY, badgeHeight, UiTheme.DANGER, mouseX, mouseY, other);
            badgeX = pos[0];
            badgeY = pos[1];
        }
        // 本模组的附魔用金色边框，与上面的外部附魔区分开：
        // 点它会切到另一个标签页，视觉上先给个提示
        List<String> sortedCarian = new ArrayList<>(carian);
        sortedCarian.sort((a, b) -> {
            EnchantmentMeta ma = EnchantmentCodex.get(a);
            EnchantmentMeta mb = EnchantmentCodex.get(b);
            if (ma == null || mb == null) {
                return 0;
            }
            return ma.getDisplayName().getString().compareTo(mb.getDisplayName().getString());
        });
        for (String id : sortedCarian) {
            EnchantmentMeta target = EnchantmentCodex.get(id);
            if (target == null) {
                continue;
            }
            int[] pos = placeBadge(g, font, target.getDisplayName(), left, innerWidth,
                    badgeX, badgeY, badgeHeight, UiTheme.ACCENT, mouseX, mouseY, id);
            badgeX = pos[0];
            badgeY = pos[1];
        }

        cursorY = badgeY + badgeHeight + 4;
        cursorY = UiTheme.wrapped(g, font, Component.translatable("carianstyle.codex.conflicts.hint"),
                left, cursorY, innerWidth, UiTheme.TEXT_DIM);
        return cursorY + 8;
    }

    @Nonnull
    private int[] placeBadge(@Nonnull GuiGraphics g, @Nonnull Font font, @Nonnull Component label,
                             int left, int innerWidth, int badgeX, int badgeY, int badgeHeight,
                             int color, int mouseX, int mouseY, @Nonnull String targetKey) {
        int badgeWidth = font.width(label) + 8;
        if (badgeX + badgeWidth > left + innerWidth) {
            badgeX = left;
            badgeY += badgeHeight + 3;
        }
        boolean hovered = UiTheme.hit(mouseX, mouseY, badgeX, badgeY, badgeWidth, badgeHeight);
        UiTheme.badge(g, font, label, badgeX, badgeY, color, hovered);
        hits.add(new HitBox(badgeX, badgeY, badgeWidth, badgeHeight, targetKey));
        return new int[]{badgeX + badgeWidth + 3, badgeY};
    }

    @Nullable
    public String mouseClicked(double mouseX, double mouseY) {
        if (!UiTheme.hit(mouseX, mouseY, x, y, width, height)) {
            return null;
        }
        for (int[] chip : levelHits) {
            if (UiTheme.hit(mouseX, mouseY, chip[0], chip[1], chip[2], chip[3])) {
                viewLevel = chip[4];
                layoutKey = null;
                return null;
            }
        }
        for (HitBox box : hits) {
            if (UiTheme.hit(mouseX, mouseY, box.x, box.y, box.width, box.height)) {
                return box.targetKey;
            }
        }
        return null;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!UiTheme.hit(mouseX, mouseY, x, y, width, height)) {
            return false;
        }
        scroll -= (int) (delta * 16);
        int max = Math.max(0, contentHeight - height + PADDING);
        if (scroll > max) {
            scroll = max;
        }
        if (scroll < 0) {
            scroll = 0;
        }
        return true;
    }

    private static final class HitBox {
        private final int x;
        private final int y;
        private final int width;
        private final int height;
        private final String targetKey;

        HitBox(int x, int y, int width, int height, String targetKey) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.targetKey = targetKey;
        }
    }
}
