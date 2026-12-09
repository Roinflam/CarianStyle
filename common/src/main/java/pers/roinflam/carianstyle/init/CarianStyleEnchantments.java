package pers.roinflam.carianstyle.init;

import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.core.registries.Registries;
import pers.roinflam.carianstyle.CarianContent;
import pers.roinflam.carianstyle.platform.CustomEnchantCategory;
import pers.roinflam.carianstyle.platform.Services;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

public class CarianStyleEnchantments {

    // 判定在 CustomEnchantCategory 里；这里是挂到附魔 category 字段上的值，Forge 上是扩展枚举，Fabric 上是 BREAKABLE

    public static final EnchantmentCategory SHIELD = Services.platform().hostCategory(CustomEnchantCategory.SHIELD);

    public static final EnchantmentCategory ARMS = Services.platform().hostCategory(CustomEnchantCategory.ARMS);

    /** 只有镐子，原版 DIGGER 连斧、锹、锄也算 */
    public static final EnchantmentCategory PICKAXE = Services.platform().hostCategory(CustomEnchantCategory.PICKAXE);

    public static final int RECOLLECT_ENCHANTABILITY = 38;

    public static final List<Enchantment> ENCHANTMENTS = new ArrayList<>();

    public static final Set<Enchantment> RECOLLECT = new HashSet<>();

    public static final Set<Enchantment> COMBAT_SKILL = new HashSet<>();

    public static final Set<Enchantment> LAW = new HashSet<>();

    public static final Set<Enchantment> DEAD = new HashSet<>();

    private static final List<Supplier<Enchantment>> REGISTERED_ENCHANTMENTS = new ArrayList<>();

    // 由 EnchantmentRegistry 按附魔清单建对象时调，要在平台的注册时机之前调完
    public static Supplier<Enchantment> registerEnchantment(String id, Enchantment enchantment) {
        Supplier<Enchantment> registered = CarianContent.register(Registries.ENCHANTMENT, id, () -> enchantment);
        REGISTERED_ENCHANTMENTS.add(registered);
        return registered;
    }

    public static int getRegisteredCount() {
        return REGISTERED_ENCHANTMENTS.size();
    }

    // 注解参数只能是编译期常量，所以 customType 写字符串、在这里映射；认 SHIELD、ARMS、PICKAXE，大小写不敏感，认不出返回 null
    public static EnchantmentCategory getCustomEnchantmentCategory(String customType) {
        CustomEnchantCategory type = CustomEnchantCategory.byName(customType);
        if (type == null) {
            return null;
        }
        return switch (type) {
            case SHIELD -> SHIELD;
            case ARMS -> ARMS;
            case PICKAXE -> PICKAXE;
        };
    }
}
