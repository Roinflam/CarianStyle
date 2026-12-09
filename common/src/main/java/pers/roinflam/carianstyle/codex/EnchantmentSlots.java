package pers.roinflam.carianstyle.codex;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.enchantment.Enchantment;
import pers.roinflam.carianstyle.utils.util.LogUtil;

import javax.annotation.Nonnull;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.List;

// Enchantment.slots 是 private final 没有 getter，getSlotItems 只返回槽位上有物品的，只能反射。
// 按类型找唯一的 EquipmentSlot[] 字段，不写死 SRG 名：写错了编译不报错，只在生产环境运行时抛异常。
// 找到不止一个就放弃并记日志，不取第一个，猜错了界面会一直显示错的槽位。
// 拿不到就返回空列表，界面略过槽位一行；纯展示信息，不值得为它冒崩溃的风险。
public final class EnchantmentSlots {

    private static final Field SLOTS_FIELD = resolve();

    private EnchantmentSlots() {
    }

    private static Field resolve() {
        Field found = null;
        for (Field field : Enchantment.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            if (field.getType() != EquipmentSlot[].class) {
                continue;
            }
            if (found != null) {
                LogUtil.warn("卡利亚式附魔 - Enchantment 中存在多个 EquipmentSlot[] 字段"
                        + "（%s 与 %s），无法确定哪个是生效槽位，已放弃读取",
                        found.getName(), field.getName());
                return null;
            }
            found = field;
        }

        if (found == null) {
            LogUtil.warn("卡利亚式附魔 - 未能在 Enchantment 中找到 EquipmentSlot[] 字段，"
                    + "百科将不显示外部附魔的生效槽位");
            return null;
        }

        try {
            found.setAccessible(true);
        } catch (Exception e) {
            LogUtil.warn("卡利亚式附魔 - 无法访问 Enchantment 的槽位字段 %s：%s",
                    found.getName(), e.getMessage());
            return null;
        }
        LogUtil.debug("卡利亚式附魔 - 已解析附魔槽位字段：%s", found.getName());
        return found;
    }

    @Nonnull
    public static List<EquipmentSlot> of(@Nonnull Enchantment enchantment) {
        if (SLOTS_FIELD == null) {
            return Collections.emptyList();
        }
        try {
            Object value = SLOTS_FIELD.get(enchantment);
            if (value instanceof EquipmentSlot[] slots) {
                return List.of(slots);
            }
        } catch (Exception e) {
            LogUtil.debug("卡利亚式附魔 - 读取 %s 的槽位失败：%s",
                    enchantment.getDescriptionId(), e.getMessage());
        }
        return Collections.emptyList();
    }

    public static boolean isAvailable() {
        return SLOTS_FIELD != null;
    }
}
