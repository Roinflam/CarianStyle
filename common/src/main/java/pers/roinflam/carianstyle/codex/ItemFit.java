package pers.roinflam.carianstyle.codex;

import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import pers.roinflam.carianstyle.platform.Services;
import pers.roinflam.carianstyle.utils.util.LogUtil;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// 要拿玩家那一份 ItemStack 原样去问：可能已带附魔、可能是看 NBT 的模组物品，也可能是附魔书。
// 两条路照 Forge 47.4.13 的 AnvilMenu.createResult、getAvailableEnchantmentResults 写；伤害类附魔的 canEnchant 放行斧头，锋利上斧只能走铁砧。
// 只按生存规则；附魔台一项拿去掉附魔的副本判，回答的是这一类物品。配置读客户端本地那份，服务端改过会有出入。
// 调用点 ItemFilter.set、InventoryPicker.open / renderRow 会对全部附魔各算一遍，这里不能加重活。
public final class ItemFit {

    public enum Status {
        FITS,
        OWNED,
        MAXED,
        BLOCKED,
        NONE
    }

    // 原版生存模式铁砧到 40 级显示「过于昂贵」
    public static final int ANVIL_LIMIT = 40;

    // 每个附魔只记一次，免得反复换物品把日志刷满
    private static final Set<String> WARNED = Collections.synchronizedSet(new HashSet<>());

    private final Status status;
    private final boolean viaTable;
    private final boolean viaAnvil;
    private final int anvilCost;
    private final boolean stackEnchanted;
    private final int ownedLevel;
    private final int maxLevel;
    private final List<EnchantmentInstance> blockers;

    private ItemFit(@Nonnull Status status, boolean viaTable, boolean viaAnvil, int anvilCost,
                    boolean stackEnchanted, int ownedLevel, int maxLevel,
                    @Nonnull List<EnchantmentInstance> blockers) {
        this.status = status;
        this.viaTable = viaTable;
        this.viaAnvil = viaAnvil;
        this.anvilCost = anvilCost;
        this.stackEnchanted = stackEnchanted;
        this.ownedLevel = ownedLevel;
        this.maxLevel = maxLevel;
        this.blockers = blockers;
    }

    // 已有附魔表和去掉附魔的副本对所有附魔都一样，只算一次，免得每个附魔都复制一遍物品
    @Nonnull
    public static Context prepare(@Nonnull ItemStack stack) {
        return new Context(stack);
    }

    @Nonnull
    public static ItemFit evaluate(@Nonnull Enchantment enchantment, @Nonnull Context context) {
        int max = enchantment.getMaxLevel();
        boolean enchanted = context.isEnchanted();

        // 已经带着的，不管它是怎么来的（命令、战利品、别的模组），先如实报「已有」
        Integer owned = context.existing.get(enchantment);
        if (owned != null) {
            if (owned >= max) {
                return new ItemFit(Status.MAXED, false, false, -1, enchanted, owned, max, Collections.emptyList());
            }
            // 没满级时要回答「还能不能用同级书再升一级」。铁砧对已有的附魔照样逐个查冲突，
            // 物品上若带着互斥的一对（命令、旧版本留下的），升级同样出不了结果
            List<EnchantmentInstance> blockers = blockersOf(enchantment, context);
            boolean anvil = blockers.isEmpty() && anvilAccepts(enchantment, context);
            int cost = anvil ? anvilCost(enchantment, context, Math.min(owned + 1, max)) : -1;
            return new ItemFit(Status.OWNED, false, anvil, cost, enchanted, owned, max, blockers);
        }

        boolean anvil = anvilAccepts(enchantment, context);
        boolean table = tableAccepts(enchantment, context);
        if (!anvil && !table) {
            return new ItemFit(Status.NONE, false, false, -1, enchanted, 0, max, Collections.emptyList());
        }
        if (!anvil && enchanted) {
            // 只剩附魔台一条路，而这一件已经附过魔、进不了附魔台：对这一件来说就是附不上。
            // 留着 viaTable，让界面能解释「换一件没附过魔的同类物品就行」
            return new ItemFit(Status.NONE, true, false, -1, enchanted, 0, max, Collections.emptyList());
        }

        // 按铁砧结算的写法：右边放一本 1 级书，结果等级 1
        int cost = anvil ? anvilCost(enchantment, context, 1) : -1;
        List<EnchantmentInstance> blockers = blockersOf(enchantment, context);
        if (!blockers.isEmpty()) {
            return new ItemFit(Status.BLOCKED, table, anvil, cost, enchanted, 0, max, blockers);
        }
        return new ItemFit(Status.FITS, table, anvil, cost, enchanted, 0, max, Collections.emptyList());
    }

    // isCompatibleWith 要两边的 checkCompatibility 都点头，不用再反查
    @Nonnull
    private static List<EnchantmentInstance> blockersOf(@Nonnull Enchantment enchantment, @Nonnull Context context) {
        List<EnchantmentInstance> blockers = null;
        for (Map.Entry<Enchantment, Integer> entry : context.existing.entrySet()) {
            Enchantment other = entry.getKey();
            if (other == enchantment || compatible(enchantment, other)) {
                continue;
            }
            if (blockers == null) {
                blockers = new ArrayList<>(2);
            }
            blockers.add(new EnchantmentInstance(other, entry.getValue()));
        }
        return blockers == null ? Collections.emptyList() : Collections.unmodifiableList(blockers);
    }

    private static boolean anvilAccepts(@Nonnull Enchantment enchantment, @Nonnull Context context) {
        ItemStack stack = context.stack;
        // 左边是附魔书时铁砧不查 canEnchant——书可以合进任何附魔
        if (stack.is(Items.ENCHANTED_BOOK)) {
            return true;
        }
        if (!guard(enchantment, () -> enchantment.canEnchant(stack))) {
            return false;
        }
        // Forge 在铁砧结算末尾补的一刀：物品可以按「右边是哪本书」整体拒收
        ItemStack book = EnchantedBookItem.createForEnchantment(new EnchantmentInstance(enchantment, 1));
        return guard(enchantment, () -> Services.platform().isBookEnchantable(stack, book));
    }

    // 右边按全新的书算；只用来判断会不会「过于昂贵」，不追求和铁砧显示的数分毫不差
    private static int anvilCost(@Nonnull Enchantment enchantment, @Nonnull Context context, int resultLevel) {
        if (context.multiple) {
            return context.baseRepairCost + ANVIL_LIMIT;
        }
        int weight;
        try {
            switch (enchantment.getRarity()) {
                case COMMON:
                    weight = 1;
                    break;
                case UNCOMMON:
                    weight = 2;
                    break;
                case RARE:
                    weight = 4;
                    break;
                case VERY_RARE:
                    weight = 8;
                    break;
                default:
                    weight = 0;
                    break;
            }
        } catch (Exception e) {
            warnOnce(enchantment, e);
            weight = 1;
        }
        return context.baseRepairCost + Math.max(1, weight / 2) * Math.max(1, resultLevel);
    }

    private static boolean tableAccepts(@Nonnull Enchantment enchantment, @Nonnull Context context) {
        if (!context.tableSlotAccepts) {
            return false;
        }
        return guard(enchantment, () -> {
            if (enchantment.isTreasureOnly() || !enchantment.isDiscoverable()) {
                return false;
            }
            ItemStack clean = context.clean;
            boolean accepts = Services.platform().canApplyAtEnchantingTable(enchantment, clean)
                    || (clean.is(Items.BOOK) && Services.platform().isAllowedOnBooks(enchantment));
            if (!accepts) {
                return false;
            }
            // 附魔台给的等级有上限，附魔难度配置会把需求整体放大；
            // 不查这条的话重力、催眠烟雾这类会被标成「附魔台」，玩家白刷。
            for (int level = enchantment.getMinLevel(); level <= enchantment.getMaxLevel(); level++) {
                if (enchantment.getMinCost(level) <= context.tableReach) {
                    return true;
                }
            }
            return false;
        });
    }

    // 判定出错按不能共存算：宁可多报一条冲突，不让玩家白花经验
    private static boolean compatible(@Nonnull Enchantment a, @Nonnull Enchantment b) {
        try {
            return a.isCompatibleWith(b);
        } catch (Exception e) {
            warnOnce(a, e);
            return false;
        }
    }

    // 这些方法都可能被别的模组覆写，一个出错不该让整个筛选失败
    private static boolean guard(@Nonnull Enchantment enchantment, @Nonnull Check check) {
        try {
            return check.test();
        } catch (Exception e) {
            warnOnce(enchantment, e);
            return false;
        }
    }

    private static void warnOnce(@Nonnull Enchantment enchantment, @Nonnull Exception e) {
        if (WARNED.add(enchantment.getDescriptionId())) {
            LogUtil.warn("卡利亚式附魔 - 百科判定附魔 %s 能否附到物品上时出错（同一附魔只提示一次）：%s",
                    enchantment.getDescriptionId(), e);
        }
    }

    @FunctionalInterface
    private interface Check {
        boolean test();
    }

    @Nonnull
    public Status getStatus() {
        return status;
    }

    // NONE 时为 true 表示只能走附魔台、但这一件已经附过魔
    public boolean isViaTable() {
        return viaTable;
    }

    // OWNED 时表示能否再用同级书升一级，已含冲突检查
    public boolean isViaAnvil() {
        return viaAnvil;
    }

    public int getAnvilCost() {
        return anvilCost;
    }

    public boolean isAnvilTooExpensive() {
        return viaAnvil && anvilCost >= ANVIL_LIMIT;
    }

    public boolean isStackEnchanted() {
        return stackEnchanted;
    }

    // FITS 只说明这类物品收它，这一件附过魔、铁砧又嫌贵的话哪条路都走不通；
    // 选择器的「还能附 N 个」和压暗都按这个算，和详情卡片的结论一致。
    public boolean isActionable() {
        switch (status) {
            case FITS:
                return (viaAnvil && !isAnvilTooExpensive()) || (viaTable && !stackEnchanted);
            case OWNED:
                return viaAnvil && !isAnvilTooExpensive();
            default:
                return false;
        }
    }

    public int getOwnedLevel() {
        return ownedLevel;
    }

    public int getMaxLevel() {
        return maxLevel;
    }

    // BLOCKED 时是挡住它附上去的，OWNED 时是挡住它升级的
    @Nonnull
    public List<EnchantmentInstance> getBlockers() {
        return blockers;
    }

    public static final class Context {

        private final ItemStack stack;

        private final ItemStack clean;

        private final Map<Enchantment, Integer> existing;

        private final boolean tableSlotAccepts;

        // 满书架第三档 30 级，抽附魔时再加 1 + 两次 nextInt(附魔能力/4 + 1)，乘 1 + [-0.15, 0.15)；
        // 上限 round((31 + 2 × (附魔能力/4)) × 1.15)。按原版 15 个书架算，别的模组借 EnchantmentLevelSetEvent 抬等级的不管。
        private final int tableReach;

        private final int baseRepairCost;

        // 铁砧上整组合书一律过于昂贵
        private final boolean multiple;

        private Context(@Nonnull ItemStack stack) {
            this.stack = stack;
            // getEnchantments 对附魔书读 StoredEnchantments，对其它物品读 Enchantments，
            // 与铁砧取左边物品附魔用的是同一个方法
            this.existing = EnchantmentHelper.getEnchantments(stack);
            this.multiple = stack.getCount() > 1;

            // 数量取 1：附魔台的格子只放得下一个，书的 isEnchantable 还要求数量恰好为 1。
            // 附魔书去掉 Enchantments 标签也还是附魔书（存的是 StoredEnchantments），
            // 它的 isEnchantable 恒为 false，附魔台一项自然判否，不用单独处理
            ItemStack copy = stack.copyWithCount(1);
            copy.removeTagKey("Enchantments");
            this.clean = copy;

            boolean accepts;
            int reach = 0;
            try {
                // 附魔台格子的门槛：isEnchantable()（可附魔且还没附过）、附魔能力大于 0——
                // 能力为 0 时三档消耗全是 0，一个选项都不会出
                int value = Services.platform().getEnchantmentValue(copy);
                accepts = copy.isEnchantable() && value > 0;
                if (accepts) {
                    reach = Math.round((31 + 2 * (value / 4)) * 1.15f);
                }
            } catch (Exception e) {
                accepts = false;
            }
            this.tableSlotAccepts = accepts;
            this.tableReach = reach;

            int repairCost;
            try {
                repairCost = Math.max(0, stack.getBaseRepairCost());
            } catch (Exception e) {
                repairCost = 0;
            }
            this.baseRepairCost = repairCost;
        }

        public boolean isEnchanted() {
            return !existing.isEmpty();
        }

        public int getBaseRepairCost() {
            return baseRepairCost;
        }

        public boolean isMultiple() {
            return multiple;
        }

        @Nonnull
        public ItemStack getStack() {
            return stack;
        }
    }
}
