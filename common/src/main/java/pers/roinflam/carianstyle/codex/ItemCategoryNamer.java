package pers.roinflam.carianstyle.codex;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 原版和别家的附魔没有注解，只能拿 ItemProbe 的实测结果反推种类；依据是附魔台用的 canEnchant，和游戏内行为一致。
// 归类拼接而不套模板：别家附魔适用的组合是任意的，模板一落空就只能显示「未知」。
public final class ItemCategoryNamer {

    private static final Item[] ARMOR_PIECES = {
            Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE,
            Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS
    };

    private static final Item[] TOOLS = {
            Items.DIAMOND_PICKAXE, Items.DIAMOND_AXE, Items.DIAMOND_SHOVEL,
            Items.DIAMOND_HOE, Items.SHEARS, Items.FLINT_AND_STEEL
    };

    // 顺序要稳定，同一个附魔每次打开显示的种类文字得一样
    private static final Map<Item, String> SINGLE = new LinkedHashMap<>();

    static {
        SINGLE.put(Items.DIAMOND_SWORD, "sword");
        SINGLE.put(Items.DIAMOND_AXE, "axe");
        SINGLE.put(Items.DIAMOND_PICKAXE, "pickaxe");
        SINGLE.put(Items.DIAMOND_SHOVEL, "shovel");
        SINGLE.put(Items.DIAMOND_HOE, "hoe");
        SINGLE.put(Items.SHEARS, "shears");
        SINGLE.put(Items.FLINT_AND_STEEL, "flint_and_steel");
        SINGLE.put(Items.BOW, "bow");
        SINGLE.put(Items.CROSSBOW, "crossbow");
        SINGLE.put(Items.TRIDENT, "trident");
        SINGLE.put(Items.FISHING_ROD, "fishing_rod");
        SINGLE.put(Items.SHIELD, "shield");
        SINGLE.put(Items.ELYTRA, "elytra");
        SINGLE.put(Items.CARVED_PUMPKIN, "pumpkin");
        SINGLE.put(Items.DIAMOND_HELMET, "helmet");
        SINGLE.put(Items.DIAMOND_CHESTPLATE, "chestplate");
        SINGLE.put(Items.DIAMOND_LEGGINGS, "leggings");
        SINGLE.put(Items.DIAMOND_BOOTS, "boots");
    }

    private static final int TOOL_THRESHOLD = 3;

    // 「耐久」这类几乎什么都能附，逐个列出来九个词一行放不下，不如直接说「任意可附魔的物品」
    private static final int GENERIC_THRESHOLD = 7;

    private ItemCategoryNamer() {
    }

    @Nonnull
    public static Component describe(@Nonnull List<Item> items) {
        if (items.isEmpty()) {
            return Component.translatable("carianstyle.codex.itemtype.none");
        }

        List<Component> parts = new ArrayList<>();

        List<String> armor = new ArrayList<>();
        for (Item piece : ARMOR_PIECES) {
            if (items.contains(piece)) {
                armor.add(SINGLE.get(piece));
            }
        }
        boolean fullArmor = armor.size() == ARMOR_PIECES.length;
        if (fullArmor) {
            parts.add(Component.translatable("carianstyle.codex.itemtype.armor_full"));
        } else {
            for (String key : armor) {
                parts.add(name(key));
            }
        }
        // 海龟壳单独提一句：它是唯一不属于钻石护甲那一套的头部装备，
        // 有些附魔（比如水下呼吸）在它身上有特殊意义
        if (items.contains(Items.TURTLE_HELMET) && !items.contains(Items.DIAMOND_HELMET)) {
            parts.add(name("turtle_helmet"));
        }

        // 剑排在工具前：钻石斧归在工具组里，不先处理剑的话「锋利」会显示成「斧、剑」
        if (items.contains(Items.DIAMOND_SWORD)) {
            parts.add(name("sword"));
        }

        List<String> tools = new ArrayList<>();
        for (Item tool : TOOLS) {
            if (items.contains(tool)) {
                tools.add(SINGLE.get(tool));
            }
        }
        if (tools.size() >= TOOL_THRESHOLD) {
            parts.add(Component.translatable("carianstyle.codex.itemtype.tools"));
        } else {
            for (String key : tools) {
                parts.add(name(key));
            }
        }

        for (Map.Entry<Item, String> entry : SINGLE.entrySet()) {
            Item item = entry.getKey();
            if (item == Items.DIAMOND_SWORD || isArmor(item) || isTool(item)
                    || !items.contains(item)) {
                continue;
            }
            parts.add(name(entry.getValue()));
        }

        if (parts.isEmpty()) {
            return Component.translatable("carianstyle.codex.itemtype.other");
        }
        if (parts.size() >= GENERIC_THRESHOLD) {
            return Component.translatable("carianstyle.codex.itemtype.generic");
        }

        MutableComponent result = Component.empty();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                result.append(Component.translatable("carianstyle.codex.itemtype.separator"));
            }
            result.append(parts.get(i));
        }
        return result;
    }

    @Nonnull
    private static Component name(@Nonnull String key) {
        return Component.translatable("carianstyle.codex.itemtype." + key);
    }

    private static boolean isArmor(@Nonnull Item item) {
        for (Item piece : ARMOR_PIECES) {
            if (piece == item) {
                return true;
            }
        }
        return item == Items.TURTLE_HELMET;
    }

    private static boolean isTool(@Nonnull Item item) {
        for (Item tool : TOOLS) {
            if (tool == item) {
                return true;
            }
        }
        return false;
    }
}
