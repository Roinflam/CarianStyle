package pers.roinflam.carianstyle.client.gui.classic;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import pers.roinflam.carianstyle.codex.CodexTheme;
import pers.roinflam.carianstyle.client.codex.EnchantmentCodex;
import pers.roinflam.carianstyle.client.codex.ForeignCodex;
import pers.roinflam.carianstyle.client.codex.ForeignMeta;
import pers.roinflam.carianstyle.client.gui.ThemeMenu;
import pers.roinflam.carianstyle.codex.EnchantmentMeta;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.visual.toggle.VisualEffectType;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

// 不暂停游戏：开着特效开关面板能实时看到关掉某个特效的效果。
// EnchantmentCodex 第一次打开时才建：搜索索引依赖语言表，客户端资源加载完才有；首次打开有几十毫秒的构建耗时。
public final class CodexScreen extends Screen {

    // 搜索框外框从 y-5 开始画，放在 y+32 时上沿落在 y+28，和占 y+4~y+22 的标签页之间留 6px
    private static final int HEADER_HEIGHT = 62;

    private static final int MARGIN = 16;

    private static final int LIST_WIDTH = 190;

    private enum Tab {
        CODEX("carianstyle.codex.tab.codex"),
        EFFECTS("carianstyle.codex.tab.effects"),
        OTHERS("carianstyle.codex.tab.others");

        private final String langKey;

        Tab(String langKey) {
            this.langKey = langKey;
        }

        @Nonnull
        Component title() {
            return Component.translatable(langKey);
        }
    }

    private static Tab lastTab = Tab.CODEX;

    private static String lastSelectedId = null;

    private static final float ANIM_MS = 220f;

    // 比开场短：关界面时玩家已经决定要走了，多等是烦人
    private static final float CLOSE_MS = 180f;

    private static final float OPEN_SLIDE = 12f;

    // 稀有度靠光尘的数量和流速区分，不只靠颜色：暗底小面积上颜色不敏感，普通和极稀有的色值放在一起都难分。
    // 下标是 getRarityOrder()，0 最常见、3 最稀有。
    private static final int[] MOTE_COUNT = {14, 26, 42, 64};

    private static final float[] MOTE_ALPHA = {0.5f, 0.7f, 0.9f, 1.15f};

    private static final float[] MOTE_SPEED = {0.6f, 0.85f, 1.15f, 1.6f};

    // 在这之前面板一直有背景垫着，不会悬空在世界上
    private static final float SCRIM_HOLD = 0.45f;

    // 收场没有内容淡出（字是直接画上去的，没有全局透明度可调），面板得真的滑出画面；1.05 倍屏高保证最下面一行也出去
    private static final float CLOSE_SLIDE_RATIO = 1.05f;

    private long openedAt;

    // 原版 onClose() 一调界面就没了，留不出收场动画的时间：ESC 只做标记，render 把进度跑到 0 再真正关
    private long closingAt;

    private Tab tab = lastTab;

    private final CodexList list = new CodexList();

    private final CodexDetail detail = new CodexDetail();

    private final ForeignDetail foreignDetail = new ForeignDetail();

    private final CodexList foreignList = new CodexList();

    private static String lastForeignKey = null;

    private final TogglePanel togglePanel = new TogglePanel();

    private final Deque<String> history = new ArrayDeque<>();

    private EditBox searchBox;

    // 不用原版 Button：九宫格贴图的灰蓝圆角按钮和本界面不是一套样子，贴图还会跟着资源包变，旁边自绘的不会
    private final int[] backRect = new int[4];

    private final int[] reloadRect = new int[4];

    private final int[] filterRect = new int[4];

    private final int[] filterClearRect = new int[4];

    private boolean filterCompact;

    private boolean filterHovered;

    private final ItemFilter filter = new ItemFilter();

    private final InventoryPicker picker = new InventoryPicker();

    // setBordered(false) 之后 EditBox 把字画在 (getX(), getY())，不缩进也不居中，输入框坐标得和外框错开，
    // 所以点没点中输入框也按外框算。
    private final int[] searchRect = new int[4];

    private final int[] tabX = new int[Tab.values().length];

    private final int[] tabWidth = new int[Tab.values().length];

    private int tabY;

    private float indicatorX = -1f;

    private float indicatorW;

    private final ThemeMenu themeMenu = new ThemeMenu();
    private final boolean noIntro;

    public CodexScreen() {
        this(false);
    }

    public CodexScreen(boolean noIntro) {
        super(Component.translatable("carianstyle.codex.title"));
        this.noIntro = noIntro;
    }

    // -1 / null 沿用上次的
    public static void restore(int tabIndex, @Nullable String enchantId, @Nullable String foreignKey) {
        if (tabIndex >= 0 && tabIndex < Tab.values().length) {
            lastTab = Tab.values()[tabIndex];
        }
        if (enchantId != null) {
            lastSelectedId = enchantId;
        }
        if (foreignKey != null) {
            lastForeignKey = foreignKey;
        }
    }

    private void switchTheme(int index) {
        pers.roinflam.carianstyle.client.gui.CodexTheme.switchTo(
                pers.roinflam.carianstyle.client.gui.CodexTheme.values()[index],
                tab.ordinal(), lastSelectedId, lastForeignKey);
    }

    @Override
    protected void init() {
        VisualToggle.ensureLoaded();
        boolean firstInit = openedAt == 0L;
        if (firstInit) {
            // 切主题过来时把起点往前拨，展开动画和遮罩当作早已播完
            openedAt = System.currentTimeMillis() - (noIntro ? 10_000L : 0L);
        }
        // 改窗口大小会重新 init，选择器的位置是按旧布局算的，直接收起
        picker.close();
        themeMenu.close();
        // 标题那一行右端，文字和标题同一条基线（按钮字在 y + 3）
        themeMenu.layout(this.font, this.width - MARGIN, MARGIN - 13, 14, 6, 14, 2, this.width, this.height);
        detail.setFilter(filter);
        foreignDetail.setFilter(filter);

        int contentTop = MARGIN + HEADER_HEIGHT;
        int contentHeight = this.height - contentTop - MARGIN;
        int contentLeft = MARGIN;
        int contentWidth = this.width - MARGIN * 2;

        list.setBounds(contentLeft, contentTop, LIST_WIDTH, contentHeight);
        detail.setBounds(contentLeft + LIST_WIDTH + 8, contentTop,
                contentWidth - LIST_WIDTH - 8, contentHeight);
        foreignList.setBounds(contentLeft, contentTop, LIST_WIDTH, contentHeight);
        foreignDetail.setBounds(contentLeft + LIST_WIDTH + 8, contentTop,
                contentWidth - LIST_WIDTH - 8, contentHeight);
        togglePanel.setBounds(contentLeft, contentTop, contentWidth, contentHeight);

        // 槽 20 + 间隙 2 + 清除按钮 12。窄窗口里靠右的「返回 / 重载数值」会压到它们身上，被盖住的槽还会抢按钮的点击，
        // 这时改从搜索框右端让出位置。
        int filterBlock = 20 + 2 + 12;
        // 按钮宽度至少照中文的 62 / 66，文字更长时跟着加宽（英文「Reload Values」放不进 66）
        int backWidth = Math.max(62, this.font.width(Component.translatable("carianstyle.codex.back")) + 12);
        int reloadWidth = Math.max(66, this.font.width(Component.translatable("carianstyle.codex.reload")) + 12);
        int buttonsLeft = this.width - MARGIN - reloadWidth - 4 - backWidth;
        filterCompact = buttonsLeft < contentLeft + LIST_WIDTH + 8 + filterBlock + 6;
        // 紧凑时左侧控件（搜索框 + 物品槽）整体只用到按钮左边 6px 为止，搜索框吃剩下的宽度。
        // 最窄的 320 宽下按钮从 172 开始，而左栏本来要到 206——只挪物品槽不缩搜索框的话还是会撞
        int leftEnd = filterCompact ? Math.min(contentLeft + LIST_WIDTH, buttonsLeft - 6) : 0;

        // 外框 20px 高；字高 8px，所以文本 y 要落在 框顶 + 6 才是居中
        setRect(searchRect, contentLeft + 1, MARGIN + 30,
                filterCompact ? leftEnd - 1 - filterBlock - 4 - (contentLeft + 1) : LIST_WIDTH - 2, 20);
        searchBox = new EditBox(this.font,
                searchRect[0] + 6, searchRect[1] + 6, searchRect[2] - 12, 8,
                Component.translatable("carianstyle.codex.search"));
        searchBox.setMaxLength(64);
        searchBox.setResponder(text -> refreshList());
        // 关掉原版边框，改由本界面自己画一圈，与面板/按钮同一套描边
        searchBox.setBordered(false);
        addRenderableWidget(searchBox);

        setRect(backRect, buttonsLeft, MARGIN + 31, backWidth, 18);
        setRect(reloadRect, this.width - MARGIN - reloadWidth, MARGIN + 31, reloadWidth, 18);

        setRect(filterRect, filterCompact
                ? leftEnd - 1 - filterBlock
                : contentLeft + LIST_WIDTH + 8, searchRect[1], 20, 20);
        setRect(filterClearRect, filterRect[0] + filterRect[2] + 2, searchRect[1], 12, 20);

        tabY = MARGIN + 4;
        int cursorX = contentLeft;
        for (Tab value : Tab.values()) {
            int width = this.font.width(value.title()) + 18;
            tabX[value.ordinal()] = cursorX;
            tabWidth[value.ordinal()] = width;
            cursorX += width + 4;
        }

        if (firstInit && this.minecraft != null && this.minecraft.player != null) {
            filter.restore(this.minecraft.player.getInventory());
        }

        refreshList();

        if (lastSelectedId != null && EnchantmentCodex.get(lastSelectedId) != null) {
            selectEnchantment(lastSelectedId);
        } else {
            List<EnchantmentMeta> all = EnchantmentCodex.getAll();
            if (!all.isEmpty()) {
                selectEnchantment(all.get(0).getId());
            }
        }

        if (lastForeignKey != null && ForeignCodex.get(lastForeignKey) != null) {
            selectForeign(lastForeignKey);
        } else {
            List<ForeignMeta> all = ForeignCodex.getAll();
            if (!all.isEmpty()) {
                selectForeign(all.get(0).getKey());
            }
        }

        updateWidgetVisibility();
    }

    private static void setRect(int[] rect, int x, int y, int width, int height) {
        rect[0] = x;
        rect[1] = y;
        rect[2] = width;
        rect[3] = height;
    }

    private void refreshList() {
        String keyword = searchBox == null ? "" : searchBox.getValue();
        List<EnchantmentMeta> ownHits = EnchantmentCodex.search(keyword, (CodexTheme) null);
        list.setEntries(filter.apply(ownHits));
        list.select(list.getSelectedId());
        list.setEmptyHint(emptyHint(keyword, ownHits.isEmpty()));
        // 两个标签页共用同一个搜索框：切过去时结果已经是筛好的，
        // 不必再输一遍关键字
        List<ForeignMeta> foreignHits = ForeignCodex.search(keyword);
        foreignList.setEntries(filter.apply(foreignHits));
        foreignList.select(foreignList.getSelectedId());
        foreignList.setEmptyHint(emptyHint(keyword, foreignHits.isEmpty()));
    }

    // 两个列表各自判断：同一个关键字可能一边搜到、一边搜不到。
    // 搜到了却被物品筛掉时还说没有匹配，玩家会以为关键字打错了。
    @Nonnull
    private Component emptyHint(@Nonnull String keyword, boolean searchEmpty) {
        if (searchEmpty || !filter.isActive()) {
            return Component.translatable("carianstyle.codex.list.empty_search");
        }
        return Component.translatable(keyword.trim().isEmpty()
                ? "carianstyle.codex.list.empty_fit"
                : "carianstyle.codex.list.empty_search_fit");
    }

    // 历史统一由 navigateTo 记，这里不记：不然列表点选记不记、跨页跳转记不记要靠调用方自觉
    private void selectEnchantment(@Nullable String id) {
        if (id == null) {
            return;
        }
        EnchantmentMeta meta = EnchantmentCodex.get(id);
        if (meta == null) {
            return;
        }
        list.select(id);
        detail.setMeta(meta);
        lastSelectedId = id;
        updateWidgetVisibility();
    }

    private void selectForeign(@Nullable String key) {
        if (key == null) {
            return;
        }
        ForeignMeta meta = ForeignCodex.get(key);
        if (meta == null) {
            return;
        }
        foreignList.select(key);
        foreignDetail.setMeta(meta);
        lastForeignKey = key;
    }

    // 键里有冒号的是外部附魔（minecraft:knockback），本模组的是裸 id（gravitas），CodexEntry.getKey() 就按这个约定
    private void navigateTo(@Nullable String key) {
        if (key == null) {
            return;
        }
        // 历史里存的是完整键，键本身就带着属于哪个标签页，后退时不用另记标签页
        String current = currentKey();
        if (current != null && !current.equals(key)) {
            history.push(current);
            while (history.size() > 64) {
                history.removeLast();
            }
        }
        jumpTo(key);
    }

    private void jumpTo(@Nullable String key) {
        if (key == null) {
            return;
        }
        if (key.indexOf(':') >= 0) {
            switchTab(Tab.OTHERS);
            selectForeign(key);
        } else {
            switchTab(Tab.CODEX);
            selectEnchantment(key);
        }
    }

    @Nullable
    private String currentKey() {
        if (tab == Tab.CODEX) {
            return list.getSelectedId();
        }
        if (tab == Tab.OTHERS) {
            return foreignList.getSelectedId();
        }
        return null;
    }

    private int currentRarityOrder() {
        if (tab == Tab.CODEX) {
            EnchantmentMeta meta = EnchantmentCodex.get(list.getSelectedId());
            // 本模组只有三档（普通/稀有/极稀有），映射到 1~3，
            // 让它整体比原版的「常见」亮一档——毕竟这些是模组的核心内容
            return meta == null ? 0 : Math.min(3, meta.getRarityOrder() + 1);
        }
        if (tab == Tab.OTHERS) {
            ForeignMeta meta = ForeignCodex.get(foreignList.getSelectedId());
            return meta == null ? 0 : Math.min(3, meta.getRarityOrder());
        }
        return 0;
    }

    private int currentTint() {
        if (tab == Tab.CODEX) {
            EnchantmentMeta meta = EnchantmentCodex.get(list.getSelectedId());
            if (meta != null) {
                return blendWithAccent(meta.getRarityColor());
            }
        } else if (tab == Tab.OTHERS) {
            ForeignMeta meta = ForeignCodex.get(foreignList.getSelectedId());
            if (meta != null) {
                return blendWithAccent(meta.getRarityColor());
            }
        }
        return UiTheme.ACCENT;
    }

    // 不直接用稀有度色：普通的稀有度色是灰褐，直接当装饰色整个界面像掉了色；混进金色只偏一点色相
    private static int blendWithAccent(int rarityColor) {
        int ar = (UiTheme.ACCENT >> 16) & 0xFF;
        int ag = (UiTheme.ACCENT >> 8) & 0xFF;
        int ab = UiTheme.ACCENT & 0xFF;
        int rr = (rarityColor >> 16) & 0xFF;
        int rg = (rarityColor >> 8) & 0xFF;
        int rb = rarityColor & 0xFF;
        // 三七开，稀有度主导、金色只保底；六四开时普通和极稀有混出来几乎一样
        int r = (ar * 3 + rr * 7) / 10;
        int g = (ag * 3 + rg * 7) / 10;
        int b = (ab * 3 + rb * 7) / 10;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private boolean isCodexTab() {
        return tab == Tab.CODEX || tab == Tab.OTHERS;
    }

    private void switchTab(@Nonnull Tab target) {
        if (tab != target) {
            tab = target;
            lastTab = target;
            picker.close();
            // 切页时收起搜索框焦点：否则切到「特效开关」后输入框已经不画了，
            // 那个闪动的光标却还留在原处
            if (searchBox != null) {
                searchBox.setFocused(false);
            }
            // 手动切页视为重新开始浏览，之前的跳转链路作废——
            // 否则返回按钮会把人送回一个他已经主动离开的页面
            history.clear();
            updateWidgetVisibility();
        }
    }

    private void navigateBack() {
        if (history.isEmpty()) {
            return;
        }
        // 用 jumpTo 而不是直接改列表：后退目标可能在另一个标签页，
        // 需要连标签页一起切回去
        jumpTo(history.pop());
        updateWidgetVisibility();
    }

    private void reloadAll() {
        EnchantmentValues.reload();
        EnchantmentCodex.invalidate();
        ForeignCodex.invalidate();
        // 数值表与配置变了，宝藏与否、禁用与否都可能跟着变，物品判定要重算
        filter.reevaluate();
        history.clear();
        refreshList();
        String selected = list.getSelectedId();
        detail.setMeta(selected == null ? null : EnchantmentCodex.get(selected));
        updateWidgetVisibility();
    }

    private void updateWidgetVisibility() {
        boolean codex = tab == Tab.CODEX || tab == Tab.OTHERS;
        if (searchBox != null) {
            searchBox.visible = codex;
            searchBox.active = codex;
            if (!codex) {
                searchBox.setFocused(false);
            }
        }
        // 自绘按钮没有 visible/active 字段，可用性在绘制与点击时按同一条件判断，
        // 见 renderHeader 与 mouseClicked
    }

    // 遮罩不和面板共用进度：收场时面板前半程几乎不动，遮罩却已经淡掉大半，控件会浮在世界上。
    // 所以遮罩等收场过了 SCRIM_HOLD 才开始淡。
    private float scrimProgress() {
        if (closingAt == 0L) {
            return Math.min(1f, (System.currentTimeMillis() - openedAt) / (ANIM_MS * 0.6f));
        }
        float t = (System.currentTimeMillis() - closingAt) / CLOSE_MS;
        if (t <= SCRIM_HOLD) {
            return 1f;
        }
        return 1f - UiTheme.easeInCubic((t - SCRIM_HOLD) / (1f - SCRIM_HOLD));
    }

    private float animProgress() {
        long now = System.currentTimeMillis();
        if (closingAt > 0L) {
            // 收场用 easeIn，和开场的 easeOut 互为镜像；用 1 - easeOut 的话按下 ESC 那一下会猛地弹开一大截，再慢慢磨完剩下的
            return 1f - UiTheme.easeInCubic((now - closingAt) / CLOSE_MS);
        }
        return UiTheme.easeOutCubic((now - openedAt) / ANIM_MS);
    }

    @Override
    public void onClose() {
        if (closingAt == 0L) {
            // 只做标记，真正的关闭在 render 里等动画跑完
            closingAt = System.currentTimeMillis();
            return;
        }
        super.onClose();
    }

    @Override
    public void render(@Nonnull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float p = animProgress();
        if (closingAt > 0L && p <= 0f) {
            super.onClose();
            return;
        }

        float time = (System.currentTimeMillis() % 600000L) / 1000f;

        UiTheme.setTint(currentTint());

        float scrim = scrimProgress();
        g.fill(0, 0, this.width, this.height, UiTheme.withAlpha(UiTheme.SCRIM, scrim));
        UiTheme.vignette(g, this.width, this.height, scrim);

        int rarity = currentRarityOrder();
        UiTheme.motes(g, 0, 0, this.width, this.height, time,
                MOTE_COUNT[rarity], scrim * MOTE_ALPHA[rarity], MOTE_SPEED[rarity]);

        UiTheme.setReveal(closingAt > 0L ? 1f
                : Math.min(1f, (System.currentTimeMillis() - openedAt) / (ANIM_MS * 1.4f)));

        // 整体平移。用 pose 而不是逐个改坐标，文字与图标会一起动，不会各走各的。
        g.pose().pushPose();
        float slide = closingAt > 0L ? this.height * CLOSE_SLIDE_RATIO : OPEN_SLIDE;
        g.pose().translate(0f, (1f - p) * slide, 0f);

        // 选择器开着时它是模态的：底下的东西不响应悬停，免得鼠标移过选择器外的列表时
        // 那边也亮起来，让人以为点下去会选中那一行（实际只会收起选择器）
        boolean modal = picker.isOpen();
        boolean menuOpen = themeMenu.isOpen();
        int underX = modal || menuOpen ? -1 : mouseX;
        int underY = modal || menuOpen ? -1 : mouseY;

        filterHovered = false;
        renderHeader(g, underX, underY, time);

        if (tab == Tab.CODEX) {
            list.render(g, this.font, underX, underY);
            detail.render(g, this.font, underX, underY);
        } else if (tab == Tab.OTHERS) {
            foreignList.render(g, this.font, underX, underY);
            foreignDetail.render(g, this.font, underX, underY);
        } else {
            togglePanel.render(g, this.font, underX, underY);
        }

        super.render(g, underX, underY, partialTick);

        // 搜索框占位提示：自绘而不用 EditBox 自带的 hint，
        // 因为要画在 super.render 之后才不会被输入框自身的背景盖住
        if (searchBox != null && searchBox.visible && searchBox.getValue().isEmpty()
                && !searchBox.isFocused()) {
            // 坐标必须与 EditBox 无边框时的渲染点完全一致：(getX(), getY())。
            // 差 2px 就会看出占位文字和真实输入不在一条线上
            g.drawString(this.font, Component.translatable("carianstyle.codex.search"),
                    searchBox.getX(), searchBox.getY(), UiTheme.OFF, false);
        }

        if (modal && this.minecraft != null && this.minecraft.player != null) {
            picker.render(g, this.font, this.minecraft.player.getInventory(), mouseX, mouseY,
                    filter.getSourceSlot());
        } else if (filterHovered && closingAt == 0L) {
            renderFilterTooltip(g, mouseX, mouseY);
        }
        if (menuOpen) {
            renderThemeMenu(g, mouseX, mouseY);
        } else if (!modal && closingAt == 0L && themeMenu.overButton(mouseX, mouseY)) {
            g.renderTooltip(this.font, Component.translatable("carianstyle.codex.ui_theme.tip"), mouseX, mouseY);
        }

        g.pose().popPose();
    }

    private void renderHeader(@Nonnull GuiGraphics g, int mouseX, int mouseY, float time) {
        int left = MARGIN;
        int right = this.width - MARGIN;

        g.drawString(this.font, this.title, left, MARGIN - 10, UiTheme.ACCENT, false);
        renderThemeButton(g, mouseX, mouseY);

        for (Tab value : Tab.values()) {
            int index = value.ordinal();
            boolean active = value == tab;
            boolean hovered = UiTheme.hit(mouseX, mouseY, tabX[index], tabY, tabWidth[index], 18);

            g.fill(tabX[index], tabY, tabX[index] + tabWidth[index], tabY + 18,
                    active ? UiTheme.ACCENT_FILL : (hovered ? UiTheme.PANEL_HOVER : UiTheme.PANEL));
            UiTheme.border(g, tabX[index], tabY, tabWidth[index], 18,
                    active ? UiTheme.ACCENT : UiTheme.BORDER);
            g.drawString(this.font, value.title(), tabX[index] + 9, tabY + 5,
                    active ? UiTheme.ACCENT : UiTheme.TEXT, false);
        }

        int targetX = tabX[tab.ordinal()];
        int targetW = tabWidth[tab.ordinal()];
        if (indicatorX < 0f) {
            indicatorX = targetX;
            indicatorW = targetW;
        } else {
            indicatorX += (targetX - indicatorX) * 0.25f;
            indicatorW += (targetW - indicatorW) * 0.25f;
        }
        g.fill((int) indicatorX, tabY + 18, (int) (indicatorX + indicatorW), tabY + 20,
                UiTheme.ACCENT);

        if (searchBox != null && searchBox.visible) {
            g.fill(searchRect[0], searchRect[1],
                    searchRect[0] + searchRect[2], searchRect[1] + searchRect[3], UiTheme.PANEL);
            UiTheme.border(g, searchRect[0], searchRect[1], searchRect[2], searchRect[3],
                    searchBox.isFocused() ? UiTheme.ACCENT : UiTheme.BORDER);
        }

        if (isCodexTab()) {
            renderFilterSlot(g, mouseX, mouseY);
        }

        // 返回按钮只在真能返回时才画：常驻置灰的按钮像装饰或者像坏了；按需出现时正好是刚跳转过来的时候，用途不言自明
        if (isCodexTab() && !history.isEmpty()) {
            UiTheme.button(g, this.font, Component.translatable("carianstyle.codex.back"),
                    backRect[0], backRect[1], backRect[2], backRect[3],
                    true, mouseX, mouseY);
        }

        // 重载数值：只重载本模组的 enchantment_values.json，
        // 对原版和其它模组的附魔没有任何作用，所以只在「附魔百科」页出现。
        // 摆一个按下去什么都不会变的按钮，比不摆更糟
        if (tab == Tab.CODEX) {
            UiTheme.button(g, this.font, Component.translatable("carianstyle.codex.reload"),
                    reloadRect[0], reloadRect[1], reloadRect[2], reloadRect[3],
                    true, mouseX, mouseY);
        }

        Component stat;
        if (tab == Tab.CODEX) {
            stat = Component.translatable("carianstyle.codex.stat.count",
                    list.entryCount(), EnchantmentCodex.getAll().size());
        } else if (tab == Tab.OTHERS) {
            stat = Component.translatable("carianstyle.codex.stat.count",
                    foreignList.entryCount(), ForeignCodex.getAll().size());
        } else {
            stat = Component.translatable("carianstyle.codex.stat.effects",
                    enabledEffectCount(), VisualEffectType.values().length);
        }
        int statWidth = this.font.width(stat);
        g.drawString(this.font, stat, right - statWidth, tabY + 5, UiTheme.TEXT_DIM, false);

        int dividerY = MARGIN + HEADER_HEIGHT - 6;
        UiTheme.divider(g, left, dividerY, right - left);
        UiTheme.sweep(g, left, dividerY, right - left, time, 0f);
    }

    private void renderThemeButton(@Nonnull GuiGraphics g, int mouseX, int mouseY) {
        int[] r = themeMenu.button();
        boolean open = themeMenu.isOpen();
        boolean hovered = UiTheme.button(g, this.font, Component.empty(), r[0], r[1], r[2], r[3], true,
                open ? r[0] : mouseX, open ? r[1] : mouseY);
        int color = hovered ? UiTheme.ACCENT : UiTheme.TEXT;
        int tx = r[0] + themeMenu.padX();
        g.drawString(this.font, pers.roinflam.carianstyle.client.gui.CodexTheme.current().title(),
                tx, r[1] + (r[3] - this.font.lineHeight) / 2 + 1, color, false);
        ThemeMenu.arrow(g, r[0] + r[2] - themeMenu.padX() - ThemeMenu.ARROW_W, r[1] + (r[3] - 3) / 2, open, color);
    }

    private void renderThemeMenu(@Nonnull GuiGraphics g, int mouseX, int mouseY) {
        int[] p = themeMenu.panel();
        g.pose().pushPose();
        g.pose().translate(0f, 0f, 400f);
        g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], UiTheme.PANEL);
        UiTheme.border(g, p[0], p[1], p[2], p[3], UiTheme.ACCENT);
        pers.roinflam.carianstyle.client.gui.CodexTheme[] all = pers.roinflam.carianstyle.client.gui.CodexTheme.values();
        pers.roinflam.carianstyle.client.gui.CodexTheme current = pers.roinflam.carianstyle.client.gui.CodexTheme.current();
        int hover = themeMenu.rowAt(mouseX, mouseY);
        int rowH = themeMenu.rowH();
        for (int i = 0; i < all.length; i++) {
            int y = themeMenu.rowY(i);
            boolean on = all[i] == current;
            if (on) {
                g.fill(p[0] + 1, y, p[0] + p[2] - 1, y + rowH, UiTheme.ACCENT_FILL);
            } else if (i == hover) {
                g.fill(p[0] + 1, y, p[0] + p[2] - 1, y + rowH, UiTheme.PANEL_HOVER);
            }
            if (on) {
                ThemeMenu.diamond(g, themeMenu.textX() - ThemeMenu.MARK_W, y + (rowH - 5) / 2, UiTheme.ACCENT);
            }
            int color = on || i == hover ? UiTheme.ACCENT : UiTheme.TEXT;
            g.drawString(this.font, ThemeMenu.name(i), themeMenu.textX(), y + (rowH - this.font.lineHeight) / 2 + 1,
                    color, false);
        }
        g.pose().popPose();
    }

    // 说明写两行：空着时第二行写用途，不然一个空方框没人看得懂；放了物品后第二行换成两份百科的合计
    private void renderFilterSlot(@Nonnull GuiGraphics g, int mouseX, int mouseY) {
        int fx = filterRect[0];
        int fy = filterRect[1];
        int fw = filterRect[2];
        int fh = filterRect[3];
        boolean hovered = UiTheme.hit(mouseX, mouseY, fx, fy, fw, fh);
        ItemStack stack = filter.getStack();

        g.fill(fx, fy, fx + fw, fy + fh, hovered ? UiTheme.PANEL_HOVER : UiTheme.PANEL);
        UiTheme.border(g, fx, fy, fw, fh,
                picker.isOpen() || hovered ? UiTheme.ACCENT : (stack != null ? UiTheme.TEXT_DIM : UiTheme.BORDER));

        int textX = fx + fw + 6;
        if (stack != null) {
            g.renderItem(stack, fx + 2, fy + 2);
            g.renderItemDecorations(this.font, stack, fx + 2, fy + 2);

            int[] c = filterClearRect;
            boolean clearHovered = UiTheme.hit(mouseX, mouseY, c[0], c[1], c[2], c[3]);
            g.fill(c[0], c[1], c[0] + c[2], c[1] + c[3], clearHovered ? UiTheme.PANEL_HOVER : UiTheme.PANEL);
            UiTheme.border(g, c[0], c[1], c[2], c[3], clearHovered ? UiTheme.DANGER : UiTheme.BORDER);
            g.drawString(this.font, "×", c[0] + (c[2] - this.font.width("×")) / 2 + 1, c[1] + 6,
                    clearHovered ? UiTheme.DANGER : UiTheme.TEXT_DIM, false);
            textX = c[0] + c[2] + 6;
        } else {
            int cx = fx + fw / 2;
            int cy = fy + fh / 2;
            int plus = hovered ? UiTheme.ACCENT : UiTheme.OFF;
            g.fill(cx - 4, cy, cx + 4, cy + 1, plus);
            g.fill(cx, cy - 4, cx + 1, cy + 4, plus);
        }

        // 窄窗口里槽挤在搜索框右端，旁边没地方写字，说明改由悬停提示承担（见 render 末尾）
        filterHovered = hovered;
        if (filterCompact) {
            return;
        }

        // 右边界停在这一帧实际画出来的最左那个按钮左侧（条件与 renderHeader 里的绘制条件一致）。
        // 不能一律按「返回」按钮算：它大部分时候不显示，按它算的话窄屏上只剩十几像素，物品名一个字都放不下
        int limit = this.width - MARGIN;
        if (!history.isEmpty()) {
            limit = backRect[0];
        } else if (tab == Tab.CODEX) {
            limit = reloadRect[0];
        }
        int textWidth = limit - 8 - textX;
        if (textWidth < 24) {
            return;
        }
        if (stack != null) {
            UiTheme.trimmed(g, this.font, stack.getHoverName(), textX, fy + 1, textWidth, UiTheme.TEXT);
            UiTheme.trimmed(g, this.font, filterSummary(), textX, fy + 11, textWidth,
                    filter.getFitCount() > 0 ? UiTheme.ON : UiTheme.TEXT_DIM);
        } else {
            UiTheme.trimmed(g, this.font, Component.translatable("carianstyle.codex.filter.empty_title"),
                    textX, fy + 1, textWidth, hovered ? UiTheme.ACCENT : UiTheme.TEXT_DIM);
            UiTheme.trimmed(g, this.font, Component.translatable("carianstyle.codex.filter.empty_hint"),
                    textX, fy + 11, textWidth, UiTheme.OFF);
        }
    }

    @Nonnull
    private Component filterSummary() {
        if (filter.getExpensiveCount() > 0) {
            return Component.translatable("carianstyle.codex.filter.summary_expensive",
                    filter.getFitCount(), filter.getBlockedCount(), filter.getExpensiveCount());
        }
        return Component.translatable("carianstyle.codex.filter.summary",
                filter.getFitCount(), filter.getBlockedCount());
    }

    // 窄窗口下槽旁边没有字，全靠这个提示；宽窗口旁边虽然写着，也照样给，两种宽度行为一致
    private void renderFilterTooltip(@Nonnull GuiGraphics g, int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>(3);
        ItemStack stack = filter.getStack();
        if (stack == null) {
            lines.add(Component.translatable("carianstyle.codex.filter.empty_title"));
            lines.add(Component.translatable("carianstyle.codex.filter.empty_hint")
                    .withStyle(style -> style.withColor(UiTheme.TEXT_DIM & 0xFFFFFF)));
        } else {
            lines.add(stack.getHoverName());
            lines.add(filterSummary().copy().withStyle(style -> style.withColor(UiTheme.ON & 0xFFFFFF)));
            lines.add(Component.translatable("carianstyle.codex.filter.slot_tip")
                    .withStyle(style -> style.withColor(UiTheme.TEXT_DIM & 0xFFFFFF)));
        }
        // 抬高深度：顶栏槽里的物品图标、详情里的图标都画在 z≈150，提示框要压在它们上面
        g.pose().pushPose();
        g.pose().translate(0f, 0f, 200f);
        g.renderComponentTooltip(this.font, lines, mouseX, mouseY);
        g.pose().popPose();
    }

    private void togglePicker() {
        if (picker.isOpen()) {
            picker.close();
            return;
        }
        if (this.minecraft == null || this.minecraft.player == null) {
            return;
        }
        picker.open(filterRect[0], filterRect[1] + filterRect[3] + 4, this.width, this.height,
                this.minecraft.player.getInventory());
    }

    private void putItem(@Nonnull Inventory inventory, int slot) {
        filter.set(inventory.getItem(slot), slot);
        refreshList();
    }

    private void clearItem() {
        filter.clear();
        refreshList();
    }

    @Override
    public void tick() {
        super.tick();
        // 百科不暂停游戏：开着界面时来源那一格的附魔可能变了（多人服里被服务端重新同步背包等），
        // 跟着更新，免得结论和手里的东西对不上
        if (filter.isActive() && this.minecraft != null && this.minecraft.player != null
                && filter.follow(this.minecraft.player.getInventory())) {
            refreshList();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // ESC 先收起选择器，再按一次才关界面——和原版下拉菜单的习惯一致
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && picker.isOpen()) {
            picker.close();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && themeMenu.isOpen()) {
            themeMenu.close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private static int enabledEffectCount() {
        int count = 0;
        for (VisualEffectType type : VisualEffectType.values()) {
            if (VisualToggle.isEnabled(type)) {
                count++;
            }
        }
        return count;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // 展开过程中界面整体在平移，命中区域与看到的位置差最多 12px。
        // 动画只有 0.22 秒，这期间直接吞掉点击比让玩家点空一次更好。
        if (animProgress() < 1f) {
            return true;
        }

        // 选择器开着时它独占点击：点格子放入物品，点外面只收起选择器、不穿透到底下
        if (picker.isOpen()) {
            if (this.minecraft == null || this.minecraft.player == null) {
                picker.close();
                return true;
            }
            Inventory inventory = this.minecraft.player.getInventory();
            int result = picker.mouseClicked(mouseX, mouseY, inventory);
            if (result >= 0) {
                picker.close();
                putItem(inventory, result);
            } else if (result == InventoryPicker.CLEAR) {
                picker.close();
                clearItem();
            }
            return true;
        }
        int themeClick = themeMenu.click(mouseX, mouseY);
        if (themeClick >= 0) {
            switchTheme(themeClick);
            return true;
        }
        if (themeClick == ThemeMenu.CONSUMED) {
            return true;
        }

        // 搜索框：命中范围由外框决定，而不是 EditBox 自己的（很窄的）边界
        if (searchBox != null && searchBox.visible
                && UiTheme.hit(mouseX, mouseY, searchRect[0], searchRect[1],
                searchRect[2], searchRect[3])) {
            searchBox.setFocused(true);
            setFocused(searchBox);
            return true;
        }
        if (searchBox != null && searchBox.isFocused()) {
            // 点到别处就收起光标，否则那个闪动的下划线会一直挂在那儿
            searchBox.setFocused(false);
        }

        // 自绘按钮：判定条件与 renderHeader 中的绘制条件保持一致。
        // 放在物品槽之前：布局已保证两者不重叠，万一重叠，也该由画在上面的按钮接住点击
        if (tab == Tab.CODEX
                && UiTheme.hit(mouseX, mouseY, reloadRect[0], reloadRect[1], reloadRect[2], reloadRect[3])) {
            reloadAll();
            return true;
        }
        if (isCodexTab() && !history.isEmpty()
                && UiTheme.hit(mouseX, mouseY, backRect[0], backRect[1], backRect[2], backRect[3])) {
            navigateBack();
            return true;
        }

        // 放入物品槽：左键开选择器，右键直接清除（与 JEI 之类幽灵物品槽的习惯一致）；
        // 判定条件与 renderHeader 中的绘制条件保持一致
        if (isCodexTab()) {
            if (filter.isActive() && UiTheme.hit(mouseX, mouseY, filterClearRect[0], filterClearRect[1],
                    filterClearRect[2], filterClearRect[3])) {
                clearItem();
                return true;
            }
            if (UiTheme.hit(mouseX, mouseY, filterRect[0], filterRect[1], filterRect[2], filterRect[3])) {
                if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                    clearItem();
                } else {
                    togglePicker();
                }
                return true;
            }
        }

        for (Tab value : Tab.values()) {
            int index = value.ordinal();
            if (UiTheme.hit(mouseX, mouseY, tabX[index], tabY, tabWidth[index], 18)) {
                switchTab(value);
                return true;
            }
        }

        if (tab == Tab.CODEX) {
            String clickedInList = list.mouseClicked(mouseX, mouseY);
            if (clickedInList != null) {
                // 列表点选不记历史：在列表里翻是浏览，左边一直摆着；点冲突徽章才是跳走，原来那个附魔从视野里消失了，才需要一条回路。
                // 都记的话返回按钮几乎一直亮着，看不出是为跳转准备的。
                selectEnchantment(clickedInList);
                return true;
            }
            String clickedConflict = detail.mouseClicked(mouseX, mouseY);
            if (clickedConflict != null) {
                navigateTo(clickedConflict);
                return true;
            }
        } else if (tab == Tab.OTHERS) {
            String clickedInList = foreignList.mouseClicked(mouseX, mouseY);
            if (clickedInList != null) {
                selectForeign(clickedInList);
                return true;
            }
            String clickedConflict = foreignDetail.mouseClicked(mouseX, mouseY);
            if (clickedConflict != null) {
                navigateTo(clickedConflict);
                return true;
            }
        } else if (togglePanel.mouseClicked(mouseX, mouseY)) {
            return true;
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (picker.isOpen() || themeMenu.isOpen()) {
            // 选择器是模态的，底下的列表不该在它开着时被滚走
            return true;
        }
        if (tab == Tab.CODEX) {
            if (list.mouseScrolled(mouseX, mouseY, delta) || detail.mouseScrolled(mouseX, mouseY, delta)) {
                return true;
            }
        } else if (tab == Tab.OTHERS) {
            if (foreignList.mouseScrolled(mouseX, mouseY, delta)
                    || foreignDetail.mouseScrolled(mouseX, mouseY, delta)) {
                return true;
            }
        } else if (togglePanel.mouseScrolled(mouseX, mouseY, delta)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        // 不暂停，开着界面能实时看到特效开关的效果
        return false;
    }

    private static final class TogglePanel {

        private static final int HEADER_HEIGHT = 22;

        private static final int ROW_HEIGHT = 26;

        private static final int BOX_SIZE = 12;

        private int scroll;

        private int contentHeight;

        private final List<Object[]> hits = new ArrayList<>();

        private int x;
        private int y;
        private int width;
        private int height;

        void setBounds(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        void render(@Nonnull GuiGraphics g, @Nonnull Font font,
                    int mouseX, int mouseY) {
            UiTheme.panel(g, x, y, width, height, UiTheme.PANEL);
            hits.clear();

            g.enableScissor(x + 1, y + 1, x + width - 1, y + height - 1);

            int cursorY = y + 6 - scroll;
            int left = x + 10;
            int innerWidth = width - 24;

            for (VisualEffectType.Category category : VisualEffectType.Category.values()) {
                cursorY = renderCategory(g, font, category, cursorY, left, innerWidth, mouseX, mouseY);
            }

            g.disableScissor();

            contentHeight = cursorY - (y + 6 - scroll) + 6;
            UiTheme.scrollbar(g, x + width - 4, y + 1, height - 2, contentHeight, scroll);
        }

        private int renderCategory(@Nonnull GuiGraphics g,
                                   @Nonnull Font font,
                                   @Nonnull VisualEffectType.Category category,
                                   int cursorY, int left, int innerWidth, int mouseX, int mouseY) {
            g.fill(left - 4, cursorY, left + innerWidth + 4, cursorY + HEADER_HEIGHT, UiTheme.PANEL_ALT);
            g.drawString(font, category.getDisplayName(), left, cursorY + 7, UiTheme.ACCENT, false);

            Component allOn = Component.translatable("carianstyle.codex.effects.all_on");
            Component allOff = Component.translatable("carianstyle.codex.effects.all_off");
            int offWidth = font.width(allOff) + 8;
            int onWidth = font.width(allOn) + 8;
            int offX = left + innerWidth - offWidth;
            int onX = offX - onWidth - 4;

            boolean onHovered = UiTheme.hit(mouseX, mouseY, onX, cursorY + 4, onWidth, 14);
            boolean offHovered = UiTheme.hit(mouseX, mouseY, offX, cursorY + 4, offWidth, 14);

            g.fill(onX, cursorY + 4, onX + onWidth, cursorY + 18,
                    onHovered ? UiTheme.PANEL_HOVER : UiTheme.PANEL);
            UiTheme.border(g, onX, cursorY + 4, onWidth, 14, UiTheme.ON);
            g.drawString(font, allOn, onX + 4, cursorY + 7, UiTheme.ON, false);

            g.fill(offX, cursorY + 4, offX + offWidth, cursorY + 18,
                    offHovered ? UiTheme.PANEL_HOVER : UiTheme.PANEL);
            UiTheme.border(g, offX, cursorY + 4, offWidth, 14, UiTheme.OFF);
            g.drawString(font, allOff, offX + 4, cursorY + 7, UiTheme.TEXT_DIM, false);

            hits.add(new Object[]{onX, cursorY + 4, onWidth, 14, category, Boolean.TRUE});
            hits.add(new Object[]{offX, cursorY + 4, offWidth, 14, category, Boolean.FALSE});

            cursorY += HEADER_HEIGHT + 2;

            for (VisualEffectType type : VisualEffectType.values()) {
                if (type.getCategory() != category) {
                    continue;
                }
                cursorY = renderRow(g, font, type, cursorY, left, innerWidth, mouseX, mouseY);
            }

            return cursorY + 6;
        }

        private int renderRow(@Nonnull GuiGraphics g,
                              @Nonnull Font font,
                              @Nonnull VisualEffectType type,
                              int cursorY, int left, int innerWidth, int mouseX, int mouseY) {
            boolean enabled = VisualToggle.isEnabled(type);
            boolean hovered = UiTheme.hit(mouseX, mouseY, left - 4, cursorY, innerWidth + 8, ROW_HEIGHT);

            if (hovered) {
                g.fill(left - 4, cursorY, left + innerWidth + 4, cursorY + ROW_HEIGHT, UiTheme.PANEL_HOVER);
            }

            int boxY = cursorY + (ROW_HEIGHT - BOX_SIZE) / 2;
            g.fill(left, boxY, left + BOX_SIZE, boxY + BOX_SIZE,
                    enabled ? UiTheme.ON : UiTheme.PANEL);
            UiTheme.border(g, left, boxY, BOX_SIZE, BOX_SIZE, enabled ? UiTheme.ON : UiTheme.OFF);
            if (enabled) {
                g.fill(left + 3, boxY + 3, left + BOX_SIZE - 3, boxY + BOX_SIZE - 3, UiTheme.PANEL);
            }

            int textLeft = left + BOX_SIZE + 8;
            g.drawString(font, type.getDisplayName(), textLeft, cursorY + 4,
                    enabled ? UiTheme.TEXT : UiTheme.OFF, false);
            UiTheme.trimmed(g, font, type.getDescription(), textLeft, cursorY + 14,
                    innerWidth - BOX_SIZE - 90, UiTheme.TEXT_DIM);

            if (type.isInformational() && !enabled) {
                Component warn = Component.translatable("carianstyle.codex.effects.info_warning");
                int warnWidth = font.width(warn);
                g.drawString(font, warn, left + innerWidth - warnWidth, cursorY + 9,
                        UiTheme.WARN, false);
            }

            hits.add(new Object[]{left - 4, cursorY, innerWidth + 8, ROW_HEIGHT, type, null});
            return cursorY + ROW_HEIGHT;
        }

        boolean mouseClicked(double mouseX, double mouseY) {
            if (!UiTheme.hit(mouseX, mouseY, x, y, width, height)) {
                return false;
            }
            for (Object[] hit : hits) {
                int hx = (Integer) hit[0];
                int hy = (Integer) hit[1];
                int hw = (Integer) hit[2];
                int hh = (Integer) hit[3];
                if (!UiTheme.hit(mouseX, mouseY, hx, hy, hw, hh)) {
                    continue;
                }
                Object target = hit[4];
                if (target instanceof VisualEffectType type) {
                    VisualToggle.set(type, !VisualToggle.isEnabled(type));
                } else if (target instanceof VisualEffectType.Category category) {
                    VisualToggle.setCategory(category, Boolean.TRUE.equals(hit[5]));
                }
                return true;
            }
            return false;
        }

        boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!UiTheme.hit(mouseX, mouseY, x, y, width, height)) {
                return false;
            }
            scroll -= (int) (delta * ROW_HEIGHT);
            int max = Math.max(0, contentHeight - height + 6);
            if (scroll > max) {
                scroll = max;
            }
            if (scroll < 0) {
                scroll = 0;
            }
            return true;
        }
    }
}
