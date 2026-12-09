package pers.roinflam.carianstyle.base.enchantment;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nonnull;

// 不读耐久：有的工具把耐久存在自己的 NBT 里，getDamage 每次都要重建工具数据，而且和附魔无关。
// 只记物品对象、Enchantments / StoredEnchantments 列表对象和长度；原地改某一条、长度不变的看不出来，靠各处缓存定期强制重扫兜底。
public final class EquipmentStamp {

    private static final Object EMPTY_MARK = new Object();

    private Object stack;
    private Tag enchantments;
    private int enchantmentsSize;
    private Tag stored;
    private int storedSize;

    public boolean update(@Nonnull ItemStack current) {
        if (current.isEmpty()) {
            if (stack == EMPTY_MARK) {
                return false;
            }
            stack = EMPTY_MARK;
            enchantments = null;
            stored = null;
            enchantmentsSize = 0;
            storedSize = 0;
            return true;
        }
        CompoundTag tag = current.getTag();
        Tag ench = tag == null ? null : tag.get("Enchantments");
        Tag book = tag == null ? null : tag.get("StoredEnchantments");
        int enchSize = sizeOf(ench);
        int bookSize = sizeOf(book);
        if (stack == current && enchantments == ench && enchantmentsSize == enchSize
                && stored == book && storedSize == bookSize) {
            return false;
        }
        stack = current;
        enchantments = ench;
        enchantmentsSize = enchSize;
        stored = book;
        storedSize = bookSize;
        return true;
    }

    public boolean matches(@Nonnull ItemStack current) {
        if (current.isEmpty()) {
            return stack == EMPTY_MARK;
        }
        if (stack != current) {
            return false;
        }
        CompoundTag tag = current.getTag();
        Tag ench = tag == null ? null : tag.get("Enchantments");
        Tag book = tag == null ? null : tag.get("StoredEnchantments");
        return enchantments == ench && enchantmentsSize == sizeOf(ench)
                && stored == book && storedSize == sizeOf(book);
    }

    private static int sizeOf(Tag tag) {
        return tag instanceof ListTag list ? list.size() : -1;
    }
}
