package pers.roinflam.carianstyle.visual;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

// 每轮每个玩家只解析一次主手和四件护甲的附魔，读取器都查这里，不再各自调 getItemEnchantmentLevel 反复解析 NBT。
// 先用 isEnchanted() 过滤：getEnchantments 对附魔书会读 StoredEnchantments，不过滤的话拿着附魔书也会出叠层。
// 只在服务端主线程构造和读取。
public final class EquipmentEnchantContext {

    private static final Map<Enchantment, Integer> EMPTY = Collections.emptyMap();

    private final Map<Enchantment, Integer> mainHandLevels;

    private final Map<Enchantment, Integer> armorMaxLevels;

    private final Map<Enchantment, Integer> armorSumLevels;

    public EquipmentEnchantContext(@Nonnull Player player) {
        this.mainHandLevels = readSlot(player.getMainHandItem());

        Map<Enchantment, Integer> armorMax = null;
        Map<Enchantment, Integer> armorSum = null;
        for (ItemStack stack : player.getArmorSlots()) {
            if (stack.isEmpty() || !stack.isEnchanted()) {
                continue;
            }
            for (Map.Entry<Enchantment, Integer> entry : EnchantmentHelper.getEnchantments(stack).entrySet()) {
                if (armorMax == null) {
                    armorMax = new HashMap<>(8);
                    armorSum = new HashMap<>(8);
                }
                armorMax.merge(entry.getKey(), entry.getValue(), Math::max);
                armorSum.merge(entry.getKey(), entry.getValue(), Integer::sum);
            }
        }
        this.armorMaxLevels = (armorMax == null) ? EMPTY : armorMax;
        this.armorSumLevels = (armorSum == null) ? EMPTY : armorSum;
    }

    @Nonnull
    private static Map<Enchantment, Integer> readSlot(@Nonnull ItemStack stack) {
        if (stack.isEmpty() || !stack.isEnchanted()) {
            return EMPTY;
        }
        Map<Enchantment, Integer> levels = EnchantmentHelper.getEnchantments(stack);
        return levels.isEmpty() ? EMPTY : levels;
    }

    public int mainHandLevel(@Nullable Enchantment enchantment) {
        if (enchantment == null) {
            return 0;
        }
        return mainHandLevels.getOrDefault(enchantment, 0);
    }

    public int armorMaxLevel(@Nullable Enchantment enchantment) {
        if (enchantment == null) {
            return 0;
        }
        return armorMaxLevels.getOrDefault(enchantment, 0);
    }

    // 不钳等级上限：各附魔的 levelLimit 口径不一样（有的钳到 10，有的不钳），由调用方自己钳
    public int armorSumLevel(@Nullable Enchantment enchantment) {
        if (enchantment == null) {
            return 0;
        }
        return armorSumLevels.getOrDefault(enchantment, 0);
    }

    public boolean mainHandHas(@Nullable Enchantment enchantment) {
        return mainHandLevel(enchantment) > 0;
    }

    public boolean armorHas(@Nullable Enchantment enchantment) {
        return armorMaxLevel(enchantment) > 0;
    }
}
