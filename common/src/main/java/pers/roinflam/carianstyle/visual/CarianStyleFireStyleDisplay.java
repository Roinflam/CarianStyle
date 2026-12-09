package pers.roinflam.carianstyle.visual;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.enchantment.EnchantmentFireDevoured;
import pers.roinflam.carianstyle.enchantment.EnchantmentFireGivesPower;
import pers.roinflam.carianstyle.enchantment.EnchantmentHealingByFire;
import pers.roinflam.carianstyle.enchantment.EnchantmentShelterOfFire;
import pers.roinflam.carianstyle.enchantment.recollect.EnchantmentGiantFlame;

// 判定用 isOnFire()：附魔判的是 getRemainingFireTicks() > 0，服务端每刻按它维护这个同步标志位，两者等价；
// 剩余刻数本身不同步，客户端读到的恒为 0。带 hasVisualFire 的会偏乐观一档，不影响机制。
public final class CarianStyleFireStyleDisplay {

    public static final int FIRE_STYLE_BADGE = 24;

    private static final String FIRE_STYLE_NAME_KEY = "carianstyle.hud.fire_style";

    private static final int FIRE_STYLE_COLOR = 0xFF8A2A;

    // 重复 register 会抛 IllegalArgumentException，打断整个 setup
    private static boolean initialized = false;

    private CarianStyleFireStyleDisplay() {
    }

    // 要在主线程上调：StackDisplayRegistry 里是普通集合，不能并发写
    public static void register() {
        if (initialized) {
            return;
        }
        initialized = true;

        StackDisplayRegistry.register(
                FIRE_STYLE_BADGE,
                new StackDisplayRegistry.Info(FIRE_STYLE_NAME_KEY, FIRE_STYLE_COLOR),
                CarianStyleFireStyleDisplay::computeStacks);
    }

    private static StackDisplayRegistry.Stacks computeStacks(Player player,
                                                             EquipmentEnchantContext ctx) {
        boolean burning = player.isOnFire();

        int equipped = 0;
        int active = 0;

        // 巨人火焰的减伤和火焰转治疗不要求着火，装备了就算生效
        if (armorEquipped(ctx, EnchantmentGiantFlame.class)) {
            equipped++;
            active++;
        }

        if (armorEquipped(ctx, EnchantmentShelterOfFire.class)) {
            equipped++;
            if (burning) {
                active++;
            }
        }
        if (armorEquipped(ctx, EnchantmentHealingByFire.class)) {
            equipped++;
            if (burning) {
                active++;
            }
        }

        if (mainHandEquipped(ctx, EnchantmentFireGivesPower.class)) {
            equipped++;
            if (burning) {
                active++;
            }
        }
        if (mainHandEquipped(ctx, EnchantmentFireDevoured.class)) {
            equipped++;
            if (burning) {
                active++;
            }
        }

        if (equipped <= 0) {
            return StackDisplayRegistry.Stacks.NONE;
        }
        return new StackDisplayRegistry.Stacks(active, equipped);
    }

    private static boolean armorEquipped(EquipmentEnchantContext ctx,
                                         Class<? extends EnchantmentBase> enchantClass) {
        Enchantment ench = resolve(enchantClass);
        return ench != null && ctx.armorMaxLevel(ench) > 0;
    }

    private static boolean mainHandEquipped(EquipmentEnchantContext ctx,
                                            Class<? extends EnchantmentBase> enchantClass) {
        Enchantment ench = resolve(enchantClass);
        return ench != null && ctx.mainHandLevel(ench) > 0;
    }

    private static Enchantment resolve(Class<? extends EnchantmentBase> enchantClass) {
        return EnchantmentRegistry.getEnchantmentByClass(enchantClass);
    }
}
