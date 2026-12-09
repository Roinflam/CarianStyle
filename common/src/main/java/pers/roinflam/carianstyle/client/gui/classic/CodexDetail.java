package pers.roinflam.carianstyle.client.gui.classic;

import net.minecraft.client.gui.Font;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.core.registries.BuiltInRegistries;
import pers.roinflam.carianstyle.base.enchantment.LevelDecay;
import pers.roinflam.carianstyle.client.codex.EnchantmentCodex;
import pers.roinflam.carianstyle.client.codex.ModNames;
import pers.roinflam.carianstyle.codex.EnchantmentMeta;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

// 滚动条用上一帧画的时候累加出的内容高度：内容两帧之间不变，省掉先算一遍再画一遍。
// 冲突徽章的命中区域在画的时候记下，点击直接查表，不重新推算布局，画的位置和点的位置才对得上。
public final class CodexDetail {

    private static final int PADDING = 10;

    private EnchantmentMeta meta;

    @Nullable
    private ItemFilter filter;

    private int scroll;

    private int contentHeight;

    private final List<HitBox> conflictHits = new ArrayList<>();

    // 跨附魔保持：冲着公式来的人不然每点开一个附魔都要再点一次「公式」。
    // MAX_VALUE 表示跟着各自的最高级，首次打开自然落到各自的上限。
    private static int viewLevel = Integer.MAX_VALUE;

    private static int clampViewLevel(@Nonnull EnchantmentMeta meta) {
        // 只有一级时忽略偏好，直接按 1 级代入——公式档对它没有意义，
        // 显示「持续[附魔等级]×20秒」不如直接显示「持续20秒」
        if (meta.getMaxLevel() <= 1) {
            return 1;
        }
        if (viewLevel == DescriptionText.FORMULA) {
            return DescriptionText.FORMULA;
        }
        return Math.max(1, Math.min(viewLevel, meta.getMaxLevel()));
    }

    // 元素是 {x, y, w, h, level}
    private final List<int[]> levelHits = new ArrayList<>();

    private long switchedAt;

    private String layoutKey;

    // render 每帧都调，排版一次要建上百个短命对象，不缓存的话 60fps 下每秒近万个扔给 GC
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

    public void setMeta(@Nullable EnchantmentMeta meta) {
        this.meta = meta;
        this.scroll = 0;
        // 观看偏好不在这里改写：收拢只在读取时做，字段始终存玩家的原始选择。
        // 在这里收拢的话，看过一个最高 III 级的附魔 MAX_VALUE 就被覆盖成 3，再也回不去跟随最高级。
        this.switchedAt = System.currentTimeMillis();
    }

    public void render(@Nonnull GuiGraphics g, @Nonnull Font font, int mouseX, int mouseY) {
        UiTheme.panel(g, x, y, width, height, UiTheme.PANEL);
        UiTheme.corners(g, x, y, width, height, 8, UiTheme.tint());
        conflictHits.clear();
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

        // 切换附魔时内容轻微上浮淡入：跳转冲突徽章后整页内容会换掉，
        // 没有过渡的话看起来像闪了一下，分不清是换了页还是界面卡了
        float swap = UiTheme.easeOutCubic((System.currentTimeMillis() - switchedAt) / 160f);
        g.pose().pushPose();
        g.pose().translate(0f, (1f - swap) * 6f, 0f);

        int cursorY = y + PADDING - scroll;
        cursorY = renderTitle(g, font, cursorY, innerWidth);
        cursorY = DetailSections.fitCard(g, font, filter, meta.getEnchantment(),
                x + PADDING, cursorY, innerWidth);
        cursorY = renderDescription(g, font, cursorY, innerWidth);
        cursorY = renderBasics(g, font, cursorY, innerWidth);
        cursorY = renderItems(g, font, cursorY, innerWidth, mouseX, mouseY);
        cursorY = renderAcquisition(g, font, cursorY, innerWidth);
        cursorY = renderEnchantingData(g, font, cursorY, innerWidth);
        cursorY = renderConflicts(g, font, cursorY, innerWidth, mouseX, mouseY);
        cursorY = renderValues(g, font, cursorY, innerWidth);

        g.pose().popPose();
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

        // id 是给 enchantment_values.json 和 uninstallEnchantment 用的机器名，不是名字的一部分，所以压到标题行右端
        g.drawString(font, meta.getDisplayName(), left, cursorY, UiTheme.tint(), false);
        DetailSections.idChip(g, font, meta.getId(), left, cursorY, innerWidth,
                left + font.width(meta.getDisplayName()) + 16);
        cursorY += font.lineHeight + 8;

        int badgeX = left;
        badgeX += UiTheme.badge(g, font, meta.getTheme().getDisplayName(), badgeX, cursorY,
                meta.getTheme().getAccentColor(), false);
        // 稀有度徽章用稀有度自己的颜色，和列表右侧的圆点对得上
        badgeX += UiTheme.badge(g, font,
                Component.translatable("carianstyle.codex.rarity."
                        + meta.getRarity().name().toLowerCase(Locale.ROOT)),
                badgeX, cursorY, rarityColor(), false);
        if (meta.isTreasure()) {
            badgeX += UiTheme.badge(g, font, Component.translatable("carianstyle.codex.badge.treasure"),
                    badgeX, cursorY, UiTheme.WARN, false);
        }
        if (meta.isCurse()) {
            UiTheme.badge(g, font, Component.translatable("carianstyle.codex.badge.curse"),
                    badgeX, cursorY, UiTheme.DANGER, false);
        }
        cursorY += font.lineHeight + 12;

        UiTheme.divider(g, left, cursorY, innerWidth);
        return cursorY + 9;
    }

    private int rarityColor() {
        switch (meta.getRarity()) {
            case VERY_RARE:
                return 0xFFE0A05A;
            case RARE:
                return 0xFFC0A4E0;
            case UNCOMMON:
            default:
                return UiTheme.TEXT_DIM;
        }
    }

    private int renderDescription(@Nonnull GuiGraphics g, @Nonnull Font font,
                                  int cursorY, int innerWidth) {
        int left = x + PADDING;

        int maxLevel = meta.getMaxLevel();

        // 只有一级的附魔不显示等级条。
        // 「公式」和「I 级」对它来说是同一个结果——[附魔等级]×N 恒等于 N，
        // 摆两个按钮让人以为切换会有区别，实际点了什么都不变
        int chipX = left;
        int chipH = font.lineHeight + 4;
        for (int lv = DescriptionText.FORMULA; maxLevel > 1 && lv <= maxLevel; lv++) {
            Component label = DescriptionText.chipLabel(lv);
            int chipW = font.width(label) + 8;
            if (chipX + chipW > left + innerWidth) {
                chipX = left;
                cursorY += chipH + 3;
            }
            boolean active = lv == clampViewLevel(meta);
            g.fill(chipX, cursorY, chipX + chipW, cursorY + chipH,
                    active ? UiTheme.ACCENT_FILL : UiTheme.PANEL_ALT);
            UiTheme.border(g, chipX, cursorY, chipW, chipH,
                    active ? UiTheme.ACCENT : UiTheme.BORDER);
            g.drawString(font, label, chipX + 4, cursorY + 3,
                    active ? UiTheme.ACCENT : UiTheme.TEXT_DIM, false);
            levelHits.add(new int[]{chipX, cursorY, chipW, chipH, lv});
            chipX += chipW + 3;
        }
        if (maxLevel > 1) {
            cursorY += chipH + 7;
        }

        // 按标点结构逐行排版，断行由 DescriptionText 自己做——
        // 原版换行器对中文是按宽度硬切的，会把「180秒」劈成「18」「0秒」。
        int bulletIndent = 9;
        int bodyIndent = 9;
        int level = clampViewLevel(meta);
        String key = meta.getId() + '#' + level + '#' + innerWidth;
        if (!key.equals(layoutKey)) {
            layoutKey = key;
            layoutCache = DescriptionText.layout(meta.getDescription().getString(), level,
                    font, innerWidth - bulletIndent, bodyIndent);
        }

        for (DescriptionText.Line line : layoutCache) {

            int indent = bulletIndent + (line.getIndent() == 0 ? 0 : bodyIndent);
            if (line.isBlockStart()) {
                g.fill(left + 1, cursorY + 3, left + 4, cursorY + 6, UiTheme.ACCENT);
            }
            g.drawString(font, line.getText(), left + indent, cursorY, UiTheme.TEXT, false);
            cursorY += font.lineHeight + 2;
        }
        return cursorY + 6;
    }

    private int renderBasics(@Nonnull GuiGraphics g, @Nonnull Font font,
                             int cursorY, int innerWidth) {
        int left = x + PADDING;
        cursorY = UiTheme.sectionHeader(g, font,
                Component.translatable("carianstyle.codex.section.basics"), left, cursorY, innerWidth);

        cursorY = UiTheme.keyValue(g, font,
                Component.translatable("carianstyle.codex.field.max_level"),
                UiTheme.roman(meta.getMaxLevel()) + " ("
                        + meta.getMaxLevel() + ")", left, cursorY, innerWidth, UiTheme.TEXT);

        StringBuilder slotText = new StringBuilder();
        List<EquipmentSlot> slots = meta.getSlots();
        for (int i = 0; i < slots.size(); i++) {
            if (i > 0) {
                slotText.append("  ");
            }
            slotText.append(Component.translatable(
                    "carianstyle.codex.slot." + slots.get(i).getName()).getString());
        }
        if (slotText.length() == 0) {
            slotText.append("-");
        }
        cursorY = UiTheme.keyValue(g, font,
                Component.translatable("carianstyle.codex.field.slots"),
                slotText.toString(), left, cursorY, innerWidth, UiTheme.TEXT);

        // 模组内部实现分类：列表已经不按它分组了，但它决定附魔走哪条触发路径，
        // 对想读代码或配怪物触发开关的人仍然有用，所以留在这里作为一行信息
        cursorY = UiTheme.keyValue(g, font,
                Component.translatable("carianstyle.codex.field.category"),
                meta.getGroup().getDisplayName().getString(), left, cursorY, innerWidth, UiTheme.TEXT_DIM);

        return cursorY + 8;
    }

    private int renderItems(@Nonnull GuiGraphics g, @Nonnull Font font, int cursorY,
                            int innerWidth, int mouseX, int mouseY) {
        // 种类名取自注解的 type / customType；没登记翻译时回退到原始键，
        // 至少还能和注解里写的对上
        String key = "carianstyle.codex.category." + meta.getCategoryKey();
        Component category = I18n.exists(key)
                ? meta.getCategoryName()
                : Component.literal(meta.getCategoryKey());

        return DetailSections.itemTypes(g, font, category, meta.getApplicableItems(),
                x + PADDING, cursorY, innerWidth);
    }

    // 宝藏与否、会不会出现在村民交易里、附魔还在不在，都由配置决定（isTreasureVeryRaryEnchantment、allowVillagerBookTrade、uninstallEnchantment），
    // 同一个附魔在不同服务器上的获取途径可能完全不同，所以全部实时读当前配置，不写死。
    private int renderAcquisition(@Nonnull GuiGraphics g, @Nonnull Font font,
                                  int cursorY, int innerWidth) {
        int left = x + PADDING;
        cursorY = UiTheme.sectionHeader(g, font,
                Component.translatable("carianstyle.codex.section.acquisition"),
                left, cursorY, innerWidth);

        Enchantment enchantment = meta.getEnchantment();
        boolean disabled = enchantment instanceof EnchantmentBase base && base.isDisabled();

        if (disabled) {
            cursorY = bullet(g, font, Component.translatable("carianstyle.codex.acquire.disabled"),
                    left, cursorY, innerWidth, UiTheme.DANGER);
            return cursorY + 8;
        }

        boolean treasure = enchantment.isTreasureOnly();
        if (treasure) {
            // 宝藏原因接在同一条后面：它是对上一句的补充说明，
            // 单开一条项目符号会让人以为是并列的另一种获取途径
            Component reason = reasonForTreasure();
            Component treasureLine = reason == null
                    ? Component.translatable("carianstyle.codex.acquire.treasure")
                    : Component.translatable("carianstyle.codex.acquire.treasure")
                            .copy().append(" ").append(reason);
            cursorY = bullet(g, font, treasureLine, left, cursorY, innerWidth, UiTheme.WARN);
        } else {
            cursorY = bullet(g, font, Component.translatable("carianstyle.codex.acquire.table"),
                    left, cursorY, innerWidth, UiTheme.ON);
        }

        cursorY = bullet(g, font, Component.translatable("carianstyle.codex.acquire.loot"),
                left, cursorY, innerWidth, UiTheme.TEXT);

        if (enchantment.isTradeable() && ConfigLoader.allowVillagerBookTrade) {
            cursorY = bullet(g, font, Component.translatable("carianstyle.codex.acquire.villager"),
                    left, cursorY, innerWidth, UiTheme.TEXT);
        } else {
            cursorY = bullet(g, font, Component.translatable("carianstyle.codex.acquire.no_villager"),
                    left, cursorY, innerWidth, UiTheme.OFF);
        }

        return cursorY + 8;
    }

    @Nullable
    private Component reasonForTreasure() {
        switch (meta.getRarity()) {
            case VERY_RARE:
                if (ConfigLoader.isTreasureVeryRaryEnchantment) {
                    return Component.translatable("carianstyle.codex.acquire.treasure_by_config",
                            Component.translatable("carianstyle.codex.rarity.very_rare"));
                }
                break;
            case RARE:
                if (ConfigLoader.isTreasureRaryEnchantment) {
                    return Component.translatable("carianstyle.codex.acquire.treasure_by_config",
                            Component.translatable("carianstyle.codex.rarity.rare"));
                }
                break;
            case UNCOMMON:
                if (ConfigLoader.isTreasureUncommonEnchantment) {
                    return Component.translatable("carianstyle.codex.acquire.treasure_by_config",
                            Component.translatable("carianstyle.codex.rarity.uncommon"));
                }
                break;
            default:
                break;
        }
        // 配置没把这一档变成宝藏，那就是附魔自己声明的
        return Component.translatable("carianstyle.codex.acquire.treasure_by_design");
    }

    // 权重直接读附魔实例：EnchantmentBase 覆写了 getRarity()，读到的就是附魔台实际抽取用的值，不在界面里再复刻一遍配置判断。
    // 等级消耗同理，getMinCost / getMaxCost 里已经乘过 enchantingDifficulty。
    private int renderEnchantingData(@Nonnull GuiGraphics g, @Nonnull Font font,
                                     int cursorY, int innerWidth) {
        int left = x + PADDING;
        cursorY = UiTheme.sectionHeader(g, font,
                Component.translatable("carianstyle.codex.section.enchanting"),
                left, cursorY, innerWidth);

        Enchantment enchantment = meta.getEnchantment();
        int weight = enchantment.getRarity().getWeight();

        cursorY = UiTheme.keyValue(g, font,
                Component.translatable("carianstyle.codex.field.weight"),
                String.valueOf(weight), left, cursorY, innerWidth,
                ConfigLoader.useVanillaRarityWeight ? UiTheme.TEXT : UiTheme.WARN);

        // 权重的含义对多数玩家是空的，补一行对照：原版最常见的附魔是 10
        cursorY = UiTheme.keyValue(g, font,
                Component.translatable("carianstyle.codex.field.weight_mode"),
                Component.translatable(ConfigLoader.useVanillaRarityWeight
                        ? "carianstyle.codex.weight.by_rarity"
                        : "carianstyle.codex.weight.flat").getString(),
                left, cursorY, innerWidth, UiTheme.TEXT_DIM);

        int minCost = enchantment.getMinCost(1);
        int maxCost = enchantment.getMinCost(meta.getMaxLevel());
        cursorY = UiTheme.keyValue(g, font,
                Component.translatable("carianstyle.codex.field.cost"),
                minCost + " ~ " + maxCost, left, cursorY, innerWidth, UiTheme.TEXT);

        if (ConfigLoader.enchantingDifficulty != 1.0D) {
            cursorY = UiTheme.keyValue(g, font,
                    Component.translatable("carianstyle.codex.field.difficulty"),
                    "x" + trimDouble(ConfigLoader.enchantingDifficulty),
                    left, cursorY, innerWidth, UiTheme.WARN);
        }

        if (ConfigLoader.levelLimit) {
            cursorY = bullet(g, font, Component.translatable("carianstyle.codex.field.level_limit_on"),
                    left, cursorY, innerWidth, UiTheme.WARN);
        }

        if (LevelDecay.isEnabled()) {
            int threshold = LevelDecay.threshold(enchantment);
            StringBuilder samples = new StringBuilder();
            // 取满级的 2 / 5 / 10 / 20 倍，上限不同的附魔都能看到同一段曲线
            for (int multiple : new int[]{2, 5, 10, 20}) {
                int sample = threshold * multiple;
                if (samples.length() > 0) {
                    samples.append(", ");
                }
                samples.append(sample).append(" → ").append(LevelDecay.apply(enchantment, sample));
            }
            cursorY = bullet(g, font, Component.translatable("carianstyle.codex.field.level_decay_on",
                            threshold, samples.toString()),
                    left, cursorY, innerWidth, UiTheme.WARN);
        }

        return cursorY + 8;
    }

    private int bullet(@Nonnull GuiGraphics g, @Nonnull Font font, @Nonnull Component text,
                       int left, int cursorY, int innerWidth, int color) {
        g.drawString(font, "\u2022", left + 1, cursorY, color, false);
        for (FormattedCharSequence line : font.split(text, innerWidth - 10)) {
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

        List<String> conflicts = meta.getConflictIds();
        List<Enchantment> foreign = meta.getForeignConflicts();

        if (conflicts.isEmpty() && foreign.isEmpty()) {
            return UiTheme.wrapped(g, font,
                    Component.translatable("carianstyle.codex.conflicts.none"),
                    left, cursorY, innerWidth, UiTheme.TEXT_DIM) + 8;
        }

        // 整类互斥折叠成一句：战技两两互斥，逐个列出来是 24 个徽章，会把真正要记的跨分类冲突淹掉
        java.util.Set<String> sameGroup = new java.util.HashSet<>();
        if (meta.conflictsWithWholeGroup()) {
            cursorY = bullet(g, font, Component.translatable(
                            "carianstyle.codex.conflicts.whole_group",
                            meta.getGroup().getDisplayName(),
                            meta.getGroupMemberCount() - 1),
                    left, cursorY, innerWidth, UiTheme.DANGER);
            for (String id : conflicts) {
                EnchantmentMeta other = EnchantmentCodex.get(id);
                if (other != null && other.getGroup() == meta.getGroup()) {
                    sameGroup.add(id);
                }
            }
            cursorY += 2;
        }

        int badgeX = left;
        int badgeY = cursorY;
        int badgeHeight = font.lineHeight + 4;
        boolean drewAny = false;

        for (String conflictId : conflicts) {
            if (sameGroup.contains(conflictId)) {
                continue;
            }
            EnchantmentMeta other = EnchantmentCodex.get(conflictId);
            if (other == null) {
                continue;
            }
            Component label = other.getDisplayName();
            int badgeWidth = font.width(label) + 8;
            if (badgeX + badgeWidth > left + innerWidth) {
                badgeX = left;
                badgeY += badgeHeight + 3;
            }
            boolean hovered = UiTheme.hit(mouseX, mouseY, badgeX, badgeY, badgeWidth, badgeHeight);
            UiTheme.badge(g, font, label, badgeX, badgeY, UiTheme.DANGER, hovered);
            conflictHits.add(new HitBox(badgeX, badgeY, badgeWidth, badgeHeight, conflictId));
            badgeX += badgeWidth + 3;
            drewAny = true;
        }

        // 灰蓝色和本模组的红色徽章区分开，提示点下去会换到「其他附魔」页。
        // 按所属模组排序，不排的话是注册表遍历顺序，看着是乱的。
        List<Enchantment> sortedForeign = new ArrayList<>(foreign);
        sortedForeign.sort((a, b) -> {
            ResourceLocation ka = BuiltInRegistries.ENCHANTMENT.getKey(a);
            ResourceLocation kb = BuiltInRegistries.ENCHANTMENT.getKey(b);
            if (ka == null || kb == null) {
                return 0;
            }
            int byMod = ModNames.compare(ka.getNamespace(), kb.getNamespace());
            if (byMod != 0) {
                return byMod;
            }
            return Component.translatable(a.getDescriptionId()).getString()
                    .compareTo(Component.translatable(b.getDescriptionId()).getString());
        });

        for (Enchantment other : sortedForeign) {
            ResourceLocation id = BuiltInRegistries.ENCHANTMENT.getKey(other);
            if (id == null) {
                continue;
            }
            Component label = Component.translatable(other.getDescriptionId());
            int badgeWidth = font.width(label) + 8;
            if (badgeX + badgeWidth > left + innerWidth) {
                badgeX = left;
                badgeY += badgeHeight + 3;
            }
            boolean hovered = UiTheme.hit(mouseX, mouseY, badgeX, badgeY, badgeWidth, badgeHeight);
            UiTheme.badge(g, font, label, badgeX, badgeY, 0xFF8FB8E8, hovered);
            conflictHits.add(new HitBox(badgeX, badgeY, badgeWidth, badgeHeight, id.toString()));
            badgeX += badgeWidth + 3;
            drewAny = true;
        }

        if (drewAny) {
            cursorY = badgeY + badgeHeight + 4;
            cursorY = UiTheme.wrapped(g, font,
                    Component.translatable("carianstyle.codex.conflicts.hint"),
                    left, cursorY, innerWidth, UiTheme.TEXT_DIM) + 3;
        }
        return cursorY + 8;
    }

    private int renderValues(@Nonnull GuiGraphics g, @Nonnull Font font,
                             int cursorY, int innerWidth) {
        int left = x + PADDING;
        cursorY = UiTheme.sectionHeader(g, font,
                Component.translatable("carianstyle.codex.section.values"),
                left, cursorY, innerWidth);

        List<EnchantmentValues.Handle> handles = EnchantmentValues.handlesOf(meta.getId());
        if (handles.isEmpty()) {
            return UiTheme.wrapped(g, font, Component.translatable("carianstyle.codex.values.none"),
                    left, cursorY, innerWidth, UiTheme.TEXT_DIM) + 8;
        }

        // 表头：明确右侧那一列是「当前生效值」，不是默认值也不是范围
        cursorY = UiTheme.keyValue(g, font,
                Component.translatable("carianstyle.codex.values.header_name"),
                Component.translatable("carianstyle.codex.values.header_current").getString(),
                left, cursorY, innerWidth, UiTheme.TEXT_DIM);
        UiTheme.divider(g, left, cursorY - 1, innerWidth);
        cursorY += 3;

        boolean anyOverridden = false;
        for (EnchantmentValues.Handle handle : handles) {
            boolean overridden = handle.isOverridden();
            anyOverridden |= overridden;

            String current = format(handle, handle.get());

            // 数值名优先用中文；没登记翻译时回退到原始键，至少还能对上配置文件
            Component label = valueName(handle);
            UiTheme.trimmed(g, font, label, left, cursorY, innerWidth - font.width(current) - 12,
                    UiTheme.TEXT);
            int currentWidth = font.width(current);
            g.drawString(font, current, left + innerWidth - currentWidth, cursorY,
                    overridden ? UiTheme.WARN : UiTheme.TEXT, false);
            cursorY += font.lineHeight + 1;

            String detail = Component.translatable("carianstyle.codex.values.detail",
                    format(handle, handle.getDefaultValue()),
                    format(handle, handle.getMin()) + " ~ " + format(handle, handle.getMax())
            ).getString();
            g.drawString(font, detail, left + 8, cursorY,
                    overridden ? UiTheme.WARN : UiTheme.OFF, false);
            cursorY += font.lineHeight + 4;
        }

        cursorY += 2;
        if (anyOverridden) {
            for (FormattedCharSequence line : font.split(
                    Component.translatable("carianstyle.codex.values.desc_warning"), innerWidth)) {
                g.drawString(font, line, left, cursorY, UiTheme.WARN, false);
                cursorY += font.lineHeight + 1;
            }
        }
        return cursorY + 8;
    }

    // 用 I18n.exists 判断，不拿译文和键比：键名恰好等于译文时会误判。
    // 查不到就回退原始键，界面上的名字和配置文件里要改的那一行对得上。
    @Nonnull
    private Component valueName(@Nonnull EnchantmentValues.Handle handle) {
        String key = "carianstyle.value." + handle.getEnchantmentId() + "." + handle.getKey();
        return I18n.exists(key) ? Component.translatable(key) : Component.literal(handle.getKey());
    }

    @Nonnull
    private static String format(@Nonnull EnchantmentValues.Handle handle, double value) {
        return handle.isIntegral() ? String.valueOf(Math.round(value)) : trimDouble(value);
    }

    @Nonnull
    private static String trimDouble(double value) {
        if (value == Math.rint(value) && !Double.isInfinite(value)) {
            return String.valueOf((long) value);
        }
        return String.valueOf(value);
    }

    @Nullable
    public String mouseClicked(double mouseX, double mouseY) {
        if (!UiTheme.hit(mouseX, mouseY, x, y, width, height)) {
            return null;
        }
        for (int[] chip : levelHits) {
            if (UiTheme.hit(mouseX, mouseY, chip[0], chip[1], chip[2], chip[3])) {
                viewLevel = chip[4];
                return null;
            }
        }
        for (HitBox box : conflictHits) {
            if (UiTheme.hit(mouseX, mouseY, box.x, box.y, box.width, box.height)) {
                return box.targetId;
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
        private final String targetId;

        HitBox(int x, int y, int width, int height, String targetId) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.targetId = targetId;
        }
    }
}
