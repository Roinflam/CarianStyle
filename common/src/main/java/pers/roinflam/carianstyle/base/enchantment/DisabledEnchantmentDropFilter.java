package pers.roinflam.carianstyle.base.enchantment;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import pers.roinflam.carianstyle.event.EntityJoinLevelEvent;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.utils.Reference;

import javax.annotation.Nonnull;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 附魔台、交易、不带列表的 enchant_randomly 已由 EnchantmentBase 挡掉；写死列表的战利品表、别的模组自己挑附魔或直接造书的挡不住，
// 这些大多以掉落物实体进世界，所以在这里剔。剔空的附魔书换成普通书、不取消实体，依赖 addFreshEntity 返回值的模组不出岔子。
// HIGHEST：有的模组在这个事件里就把掉落物收进背包并取消实体。
// 直接进容器、背包的来路（战利品箱、进度奖励、指令给予）管不到。
@EventBusSubscriber
public final class DisabledEnchantmentDropFilter {

    private static final String TAG_ENCHANTMENTS = "Enchantments";
    private static final String ENCHANTMENT_PREFIX = Reference.MOD_ID + ":";

    private DisabledEnchantmentDropFilter() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onItemEntityJoinLevel(@Nonnull EntityJoinLevelEvent evt) {
        String[] blacklist = ConfigLoader.uninstallEnchantment;
        if (blacklist == null || blacklist.length == 0) {
            return;
        }
        if (!(evt.getEntity() instanceof ItemEntity itemEntity) || evt.loadedFromDisk() || evt.getLevel().isClientSide()) {
            return;
        }

        ItemStack stack = itemEntity.getItem();
        if (!stack.hasTag()) {
            return;
        }

        ItemStack cleaned = withoutDisabledEnchantments(stack);
        if (cleaned != stack) {
            itemEntity.setItem(cleaned);
        }
    }

    // 没东西要剔时返回原对象，否则返回新物品，不改传入的
    @Nonnull
    public static ItemStack withoutDisabledEnchantments(@Nonnull ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null
                || (!containsDisabled(tag, TAG_ENCHANTMENTS) && !containsDisabled(tag, EnchantedBookItem.TAG_STORED_ENCHANTMENTS))) {
            return stack;
        }

        ItemStack copy = stack.copy();
        CompoundTag copyTag = copy.getOrCreateTag();
        removeDisabled(copyTag, TAG_ENCHANTMENTS);
        removeDisabled(copyTag, EnchantedBookItem.TAG_STORED_ENCHANTMENTS);

        if (copy.is(Items.ENCHANTED_BOOK) && !copyTag.contains(EnchantedBookItem.TAG_STORED_ENCHANTMENTS)) {
            return new ItemStack(Items.BOOK, copy.getCount());
        }
        if (copyTag.isEmpty()) {
            copy.setTag(null);
        }
        return copy;
    }

    private static boolean containsDisabled(CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_LIST)) {
            return false;
        }
        ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            if (isDisabledEntry(list.getCompound(i))) {
                return true;
            }
        }
        return false;
    }

    private static void removeDisabled(CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_LIST)) {
            return;
        }
        ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
        list.removeIf(entry -> entry instanceof CompoundTag compound && isDisabledEntry(compound));
        // 不留空列表：空的 Enchantments 会让物品和同种无附魔物品叠不到一起
        if (list.isEmpty()) {
            tag.remove(key);
        }
    }

    /**
     * 与原版 {@code EnchantmentHelper.getEnchantmentId(CompoundTag)} 用同样的方式解析 id，
     * 原版认不出的条目（大小写不对、缺命名空间）本来也不会生效，不用管。
     */
    private static boolean isDisabledEntry(CompoundTag entry) {
        String id = entry.getString("id");
        if (!id.startsWith(ENCHANTMENT_PREFIX)) {
            return false;
        }
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key == null) {
            return false;
        }
        Enchantment enchantment = BuiltInRegistries.ENCHANTMENT.get(key);
        return enchantment instanceof EnchantmentBase base && base.isDisabled();
    }
}
