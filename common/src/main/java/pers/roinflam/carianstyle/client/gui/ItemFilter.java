package pers.roinflam.carianstyle.client.gui;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.codex.CodexEntry;
import pers.roinflam.carianstyle.client.codex.EnchantmentCodex;
import pers.roinflam.carianstyle.codex.EnchantmentMeta;
import pers.roinflam.carianstyle.client.codex.ForeignCodex;
import pers.roinflam.carianstyle.client.codex.ForeignMeta;
import pers.roinflam.carianstyle.codex.ItemFit;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

// 拿的是客户端背包那一格的副本，只用来判定，不动物品、不发包。
// 记的是格子不是物品：关掉去铁砧附完再回来，要读那一格当前的内容，恢复旧副本的话刚附上的不会出现。
// 筛选时按能不能附分组，题材分组让位：玩家这时问的是这件东西还能附什么。
public final class ItemFilter {

    private static int lastSlot = -1;

    @Nullable
    private static Item lastItem = null;

    @Nullable
    private ItemStack stack;

    private int sourceSlot = -1;

    @Nullable
    private ItemFit.Context context;

    private final Map<Enchantment, ItemFit> cache = new IdentityHashMap<>();

    private int fitCount;

    private int blockedCount;

    private int expensiveCount;

    public void set(@Nonnull ItemStack source, int slot) {
        if (source.isEmpty()) {
            clear();
            return;
        }
        this.stack = source.copy();
        this.sourceSlot = slot;
        this.context = ItemFit.prepare(this.stack);
        this.cache.clear();
        lastSlot = slot;
        lastItem = source.getItem();
        recount();
    }

    public void clear() {
        if (stack == null) {
            return;
        }
        stack = null;
        sourceSlot = -1;
        context = null;
        cache.clear();
        fitCount = 0;
        blockedCount = 0;
        expensiveCount = 0;
        lastSlot = -1;
        lastItem = null;
    }

    public void restore(@Nonnull Inventory inventory) {
        int slot = lastSlot;
        Item item = lastItem;
        if (slot < 0 || item == null || slot >= inventory.getContainerSize()) {
            return;
        }
        ItemStack current = inventory.getItem(slot);
        if (!current.isEmpty() && current.is(item)) {
            set(current, slot);
        } else {
            // 那一格已经换了东西：不要猜玩家现在想看什么，直接不恢复
            lastSlot = -1;
            lastItem = null;
        }
    }

    // 百科不暂停游戏，开着时背包照样会变。换成别的东西不跟：放上去的那件是玩家选的，不能被悄悄换掉。
    // 只看附魔、不看耐久：开着百科挨打时盔甲每掉一点耐久都重建列表，列表会一次次跳回顶部。
    public boolean follow(@Nonnull Inventory inventory) {
        if (stack == null || sourceSlot < 0 || sourceSlot >= inventory.getContainerSize()) {
            return false;
        }
        ItemStack current = inventory.getItem(sourceSlot);
        if (current.isEmpty() || !ItemStack.isSameItem(current, stack)) {
            return false;
        }
        if (EnchantmentHelper.getEnchantments(current).equals(EnchantmentHelper.getEnchantments(stack))) {
            return false;
        }
        set(current, sourceSlot);
        return true;
    }

    public void reevaluate() {
        if (stack != null) {
            set(stack, sourceSlot);
        }
    }

    public boolean isActive() {
        return stack != null;
    }

    @Nullable
    public ItemStack getStack() {
        return stack;
    }

    public int getSourceSlot() {
        return stack == null ? -1 : sourceSlot;
    }

    public boolean isStackMultiple() {
        return context != null && context.isMultiple();
    }

    public int getBaseRepairCost() {
        return context == null ? 0 : context.getBaseRepairCost();
    }

    public int getFitCount() {
        return fitCount;
    }

    public int getExpensiveCount() {
        return expensiveCount;
    }

    public int getBlockedCount() {
        return blockedCount;
    }

    @Nullable
    public ItemFit fitOf(@Nonnull Enchantment enchantment) {
        if (context == null) {
            return null;
        }
        ItemFit fit = cache.get(enchantment);
        if (fit == null) {
            fit = ItemFit.evaluate(enchantment, context);
            cache.put(enchantment, fit);
        }
        return fit;
    }

    private void recount() {
        int[] counts = new int[Group.values().length];
        for (EnchantmentMeta meta : EnchantmentCodex.getAll()) {
            Group group = groupOf(fitOf(meta.getEnchantment()));
            if (group != null) {
                counts[group.ordinal()]++;
            }
        }
        for (ForeignMeta meta : ForeignCodex.getAll()) {
            Group group = groupOf(fitOf(meta.getEnchantment()));
            if (group != null) {
                counts[group.ordinal()]++;
            }
        }
        fitCount = counts[Group.FITS.ordinal()];
        expensiveCount = counts[Group.EXPENSIVE.ordinal()];
        blockedCount = counts[Group.BLOCKED.ordinal()];
    }

    @Nullable
    private static Group groupOf(@Nonnull ItemFit fit) {
        switch (fit.getStatus()) {
            case FITS:
                // 这类物品收它，但这一件哪条路都走不通（附过魔进不了附魔台、铁砧又嫌贵）：
                // 单独成组。混在「可以附上」里，玩家照着去铁砧只会看到「过于昂贵」
                return fit.isActionable() ? Group.FITS : Group.EXPENSIVE;
            case OWNED:
            case MAXED:
                return Group.OWNED;
            case BLOCKED:
                return Group.BLOCKED;
            case NONE:
            default:
                return null;
        }
    }

    // 不走本对象的缓存，不影响当前筛选
    public static int countUsable(@Nonnull ItemStack candidate) {
        if (candidate.isEmpty()) {
            return 0;
        }
        // prepare 不改动传入的物品，直接用背包里那一份，不必复制
        ItemFit.Context ctx = ItemFit.prepare(candidate);
        int count = 0;
        for (EnchantmentMeta meta : EnchantmentCodex.getAll()) {
            if (ItemFit.evaluate(meta.getEnchantment(), ctx).isActionable()) {
                count++;
            }
        }
        for (ForeignMeta meta : ForeignCodex.getAll()) {
            if (ItemFit.evaluate(meta.getEnchantment(), ctx).isActionable()) {
                count++;
            }
        }
        return count;
    }

    @Nonnull
    public List<? extends CodexEntry> apply(@Nonnull List<? extends CodexEntry> entries) {
        if (context == null) {
            return entries;
        }
        int groups = Group.values().length;
        List<List<CodexEntry>> byGroup = new ArrayList<>(groups);
        List<List<ItemFit>> fitsByGroup = new ArrayList<>(groups);
        for (int i = 0; i < groups; i++) {
            byGroup.add(new ArrayList<>());
            fitsByGroup.add(new ArrayList<>());
        }

        int total = 0;
        for (CodexEntry entry : entries) {
            ItemFit fit = fitOf(entry.getEnchantment());
            Group group = groupOf(fit);
            if (group == null) {
                continue;
            }
            byGroup.get(group.ordinal()).add(entry);
            fitsByGroup.get(group.ordinal()).add(fit);
            total++;
        }

        List<CodexEntry> result = new ArrayList<>(total);
        for (Group group : Group.values()) {
            wrap(result, byGroup.get(group.ordinal()), fitsByGroup.get(group.ordinal()), group);
        }
        return result;
    }

    private static void wrap(@Nonnull List<CodexEntry> out, @Nonnull List<CodexEntry> entries,
                             @Nonnull List<ItemFit> fits, @Nonnull Group group) {
        // 组名里带数量：分组标题是这一组唯一一行不随滚动离开视线的信息，
        // 数量写在这里，玩家不用往下数也知道「还能附 12 个、有 3 个被挡住」
        Component name = Component.translatable(group.langKey, entries.size());
        for (int i = 0; i < entries.size(); i++) {
            out.add(new FitEntry(entries.get(i), fits.get(i), group, name));
        }
    }

    // 声明顺序就是列表顺序
    private enum Group {
        FITS("carianstyle.codex.fit.group.fits", UiTheme.ON, UiTheme.CONST_FIT_OK),
        EXPENSIVE("carianstyle.codex.fit.group.expensive", UiTheme.WARN, UiTheme.CONST_FIT_EXPENSIVE),
        OWNED("carianstyle.codex.fit.group.owned", UiTheme.ACCENT, UiTheme.CONST_FIT_OWNED),
        BLOCKED("carianstyle.codex.fit.group.blocked", UiTheme.DANGER, UiTheme.CONST_FIT_BLOCKED);

        private final String langKey;
        private final int color;
        private final int constellation;

        Group(String langKey, int color, int constellation) {
            this.langKey = langKey;
            this.color = color;
            this.constellation = constellation;
        }
    }

    static int constellationOf(@Nonnull CodexEntry entry) {
        return entry instanceof FitEntry ? ((FitEntry) entry).group.constellation : -1;
    }

    // 月相要按原条目的类型认档（本模组三档、别的模组四档）
    @Nonnull
    static CodexEntry unwrap(@Nonnull CodexEntry entry) {
        return entry instanceof FitEntry ? ((FitEntry) entry).delegate : entry;
    }

    // 键不变，列表选中、冲突跳转、后退历史只认键，包一层照常工作
    private static final class FitEntry implements CodexEntry {

        private final CodexEntry delegate;
        private final ItemFit fit;
        private final Group group;
        private final Component groupName;

        private FitEntry(@Nonnull CodexEntry delegate, @Nonnull ItemFit fit,
                         @Nonnull Group group, @Nonnull Component groupName) {
            this.delegate = delegate;
            this.fit = fit;
            this.group = group;
            this.groupName = groupName;
        }

        @Nonnull
        @Override
        public String getKey() {
            return delegate.getKey();
        }

        @Nonnull
        @Override
        public Component getDisplayName() {
            return delegate.getDisplayName();
        }

        @Override
        public int getMaxLevel() {
            return delegate.getMaxLevel();
        }

        @Nonnull
        @Override
        public Component getRarityName() {
            return delegate.getRarityName();
        }

        @Override
        public int getRarityColor() {
            return delegate.getRarityColor();
        }

        @Override
        public int getRarityOrder() {
            return delegate.getRarityOrder();
        }

        @Override
        public int getConflictCount() {
            return delegate.getConflictCount();
        }

        @Nonnull
        @Override
        public String getGroupKey() {
            return "fit." + group.name();
        }

        @Nonnull
        @Override
        public Component getGroupName() {
            return groupName;
        }

        @Override
        public int getGroupColor() {
            return group.color;
        }

        @Override
        public boolean matches(@Nullable String lowerKeyword) {
            return delegate.matches(lowerKeyword);
        }

        @Nonnull
        @Override
        public Enchantment getEnchantment() {
            return delegate.getEnchantment();
        }

        @Nullable
        @Override
        public Component getRowNote() {
            switch (fit.getStatus()) {
                case FITS:
                    if (group == Group.EXPENSIVE) {
                        return Component.translatable("carianstyle.codex.fit.note.expensive");
                    }
                    return Component.translatable(fitNoteKey());
                case OWNED:
                    return Component.translatable("carianstyle.codex.fit.note.owned",
                            UiTheme.roman(fit.getOwnedLevel()));
                case MAXED:
                    return Component.translatable("carianstyle.codex.fit.note.maxed",
                            UiTheme.roman(fit.getOwnedLevel()));
                case BLOCKED:
                    return Component.translatable("carianstyle.codex.fit.note.blocked");
                case NONE:
                default:
                    return null;
            }
        }

        // 按这一件现在实际能走的路写，和详情卡片一致：附过魔的进不了附魔台，写「附魔台」会让玩家白跑一趟；
        // 铁砧嫌贵的也不算一条路。
        @Nonnull
        private String fitNoteKey() {
            boolean table = fit.isViaTable() && !fit.isStackEnchanted();
            boolean anvil = fit.isViaAnvil() && !fit.isAnvilTooExpensive();
            if (table && anvil) {
                return "carianstyle.codex.fit.note.table";
            }
            if (table) {
                return "carianstyle.codex.fit.note.table_only";
            }
            // 只剩铁砧。附过魔的物品本来就只能走铁砧，同类新品又能上附魔台——这是常态，不必标成「仅」
            return fit.isViaTable() ? "carianstyle.codex.fit.note.anvil" : "carianstyle.codex.fit.note.anvil_only";
        }

        @Override
        public int getRowNoteColor() {
            switch (fit.getStatus()) {
                case FITS:
                    if (group == Group.EXPENSIVE) {
                        return UiTheme.WARN;
                    }
                    String key = fitNoteKey();
                    return key.endsWith("_only") ? UiTheme.WARN : UiTheme.ON;
                case OWNED:
                    return fit.isActionable() ? UiTheme.ACCENT : UiTheme.TEXT_DIM;
                case BLOCKED:
                    return UiTheme.DANGER;
                case MAXED:
                case NONE:
                default:
                    return UiTheme.TEXT_DIM;
            }
        }

        @Override
        public boolean isRowDimmed() {
            return group == Group.BLOCKED || group == Group.EXPENSIVE;
        }
    }
}
