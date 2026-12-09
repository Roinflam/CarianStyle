package pers.roinflam.carianstyle.codex;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.platform.CustomEnchantCategory;
import pers.roinflam.carianstyle.utils.util.LogUtil;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

// 拿原版代表物品逐个 canEnchant 实测，不按分类名查表：自定义分类（SHIELD / ARMS / PICKAXE）的判定在
// CustomEnchantCategory 的 lambda 里，查表覆盖不了，加新分类也容易忘了同步。
public final class ItemProbe {

    // 只放代表不放全部变体，免得把详情页撑爆；顺序就是界面上的展示顺序
    private static final Item[] PROBE_ITEMS = new Item[]{
            Items.DIAMOND_SWORD,
            Items.DIAMOND_AXE,
            Items.TRIDENT,
            Items.BOW,
            Items.CROSSBOW,
            Items.DIAMOND_PICKAXE,
            Items.DIAMOND_SHOVEL,
            Items.DIAMOND_HOE,
            Items.SHEARS,
            Items.FLINT_AND_STEEL,
            Items.FISHING_ROD,
            Items.DIAMOND_HELMET,
            Items.DIAMOND_CHESTPLATE,
            Items.DIAMOND_LEGGINGS,
            Items.DIAMOND_BOOTS,
            Items.TURTLE_HELMET,
            Items.SHIELD,
            Items.ELYTRA,
            Items.CARVED_PUMPKIN,
            Items.PLAYER_HEAD
    };

    private ItemProbe() {
    }

    @Nonnull
    public static List<Item> probe(@Nonnull AutoRegisterEnchantment annotation) {
        Predicate<Item> category = resolveCategory(annotation);
        if (category == null) {
            return Collections.emptyList();
        }

        List<Item> result = new ArrayList<>(4);
        for (Item item : PROBE_ITEMS) {
            try {
                if (category.test(item)) {
                    result.add(item);
                }
            } catch (Exception e) {
                // 判定可能被别的模组 Mixin 改过，一个物品出错不该让整个百科索引构建失败
                LogUtil.warn("卡利亚式附魔 - 探测附魔 %s 对物品 %s 的适用性时出错：%s",
                        annotation.id(), item, e.getMessage());
            }
        }
        return Collections.unmodifiableList(result);
    }

    // 原版和别家附魔没有注解，还常覆写 canEnchant 加条件（比如深海探索者只认几种靴子），
    // 所以直接问附魔本身，和附魔台的判断一致。
    @Nonnull
    public static List<Item> probeByEnchantment(@Nonnull Enchantment enchantment) {
        List<Item> result = new ArrayList<>(4);
        for (Item item : PROBE_ITEMS) {
            try {
                if (enchantment.canEnchant(new ItemStack(item))) {
                    result.add(item);
                }
            } catch (Exception e) {
                // 第三方附魔的 canEnchant 是别人写的，出异常不该让整个索引构建失败
                LogUtil.warn("卡利亚式附魔 - 探测附魔 %s 对物品 %s 的适用性时出错：%s",
                        enchantment.getDescriptionId(), item, e.getMessage());
            }
        }
        return Collections.unmodifiableList(result);
    }

    // 和 EnchantmentRegistry.registerSingle 的解析顺序一致：customType 非空时优先用自定义分类
    @Nullable
    private static Predicate<Item> resolveCategory(@Nonnull AutoRegisterEnchantment annotation) {
        String customType = annotation.customType();
        if (customType != null && !customType.isEmpty()) {
            // 直接用自定义类型自己的判定：Fabric 上挂在 category 字段上的只是 BREAKABLE
            CustomEnchantCategory custom = CustomEnchantCategory.byName(customType);
            if (custom == null) {
                LogUtil.warn("卡利亚式附魔 - 附魔 %s 声明了无法识别的 customType：%s",
                        annotation.id(), customType);
                return null;
            }
            return custom::canEnchant;
        }
        EnchantmentCategory type = annotation.type().vanilla();
        return type::canEnchant;
    }
}
