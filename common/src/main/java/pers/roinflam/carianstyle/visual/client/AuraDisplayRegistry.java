package pers.roinflam.carianstyle.visual.client;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentEventHandler;
import net.minecraft.core.registries.BuiltInRegistries;
import pers.roinflam.carianstyle.utils.Reference;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 光环激活、半径、形状全靠客户端看附近实体同步下来的装备 NBT 判断，不走网络包。
// 范围判定多是 getNearbyEntities，底层 AABB.inflate(R)，生效区是边长 2R 的正方形不是球，所以用 SQUARE；改成 distanceTo 判定的附魔才用 CIRCLE。
// 护甲常驻光环只统计 4 件护甲槽，算上手里拿着的护甲会误显示。
// 计时型、状态型光环（如重力场）客户端判断不了，要另走服务端同步，不放这里。
public final class AuraDisplayRegistry {

    public enum AuraShape {
        SQUARE,
        CIRCLE
    }

    public enum SlotScope {
        ANY_MAX,
        ARMOR_MAX,
        ARMOR_SUM
    }

    @FunctionalInterface
    public interface AuraDetector {
        double getRadius(LivingEntity entity, ScanContext ctx);
    }

    @FunctionalInterface
    public interface RadiusFunction {
        double radius(int level);
    }

    public record AuraInfo(int serialId, int color, AuraShape shape, AuraDetector detector) {
    }

    private static final List<AuraInfo> AURAS = new ArrayList<>();

    private AuraDisplayRegistry() {
    }

    public static void register(int serialId, int color, AuraShape shape, AuraDetector detector) {
        AURAS.add(new AuraInfo(serialId, color, shape, detector));
    }

    public static List<AuraInfo> getAuras() {
        return AURAS;
    }

    // 主手、副手拿着的也算，只给装在哪都生效的附魔用；护甲附魔用 fixedArmor，不然拿在手上也会显示光环
    public static AuraDetector fixed(String enchantId, double radius) {
        return new EnchantAuraDetector(enchantId, level -> radius, SlotScope.ANY_MAX, false);
    }

    public static AuraDetector fixedArmor(String enchantId, double radius) {
        return new EnchantAuraDetector(enchantId, level -> radius, SlotScope.ARMOR_MAX, false);
    }

    public static AuraDetector scaled(String enchantId, RadiusFunction fn) {
        return new EnchantAuraDetector(enchantId, fn, SlotScope.ANY_MAX, false);
    }

    public static AuraDetector scaledArmor(String enchantId, RadiusFunction fn) {
        return new EnchantAuraDetector(enchantId, fn, SlotScope.ARMOR_MAX, false);
    }

    public static AuraDetector scaledArmorSum(String enchantId, RadiusFunction fn) {
        return new EnchantAuraDetector(enchantId, fn, SlotScope.ARMOR_SUM, false);
    }

    // 圣域是盾牌附魔，所以按任意槽算；改成护甲附魔的话要另做 ARMOR_MAX 加举盾的版本
    public static AuraDetector blocking(String enchantId, double radius) {
        return new EnchantAuraDetector(enchantId, level -> radius, SlotScope.ANY_MAX, true);
    }

    private static final class EnchantAuraDetector implements AuraDetector {

        private final String enchantId;
        private final RadiusFunction radiusFunction;
        private final boolean requireBlocking;
        private final SlotScope scope;

        private Enchantment cached;
        private boolean resolved;

        EnchantAuraDetector(String enchantId, RadiusFunction radiusFunction,
                            SlotScope scope, boolean requireBlocking) {
            this.enchantId = enchantId;
            this.radiusFunction = radiusFunction;
            this.scope = scope;
            this.requireBlocking = requireBlocking;
        }

        // 注册表要等模组加载完才能用，所以第一次用到时再解析
        private Enchantment resolve() {
            if (!resolved) {
                cached = BuiltInRegistries.ENCHANTMENT.get(new ResourceLocation(Reference.MOD_ID, enchantId));
                // 仅在成功解析后才标记完成，否则下次重试
                resolved = (cached != null);
            }
            return cached;
        }

        @Override
        public double getRadius(LivingEntity entity, ScanContext ctx) {
            Enchantment ench = resolve();
            if (ench == null) {
                return -1;
            }
            int level = switch (scope) {
                case ANY_MAX -> ctx.getLevel(ench);
                case ARMOR_MAX -> ctx.getArmorLevel(ench);
                case ARMOR_SUM -> ctx.getArmorSum(ench);
            };
            if (level <= 0) {
                return -1;
            }
            if (requireBlocking && !entity.isBlocking()) {
                return -1;
            }
            return radiusFunction.radius(level);
        }
    }

    public static final class ScanContext {

        // EquipmentSlot.values() 每次都克隆数组，这里每个带附魔装备的实体都要走一遍
        private static final EquipmentSlot[] EQUIPMENT_SLOTS = EquipmentSlot.values();

        private final Map<Enchantment, Integer> levels = new HashMap<>();
        private final Map<Enchantment, Integer> armorMaxLevels = new HashMap<>();
        private final Map<Enchantment, Integer> armorLevels = new HashMap<>();

        public ScanContext(LivingEntity entity) {
            for (EquipmentSlot slot : EQUIPMENT_SLOTS) {
                ItemStack stack = entity.getItemBySlot(slot);
                if (stack.isEmpty()) {
                    continue;
                }
                boolean isArmor = slot.getType() == EquipmentSlot.Type.ARMOR;
                // 附魔书里存的不算（见 EnchantmentEventHandler#ownEnchantments）
                for (Map.Entry<Enchantment, Integer> e : EnchantmentEventHandler.ownEnchantments(stack).entrySet()) {
                    // 和效果一致：只认附魔适用的槽位（拿在手上的护甲不显示），见 EnchantmentBase#worksIn
                    if (e.getKey() instanceof EnchantmentBase base && !base.worksIn(slot)) {
                        continue;
                    }
                    levels.merge(e.getKey(), e.getValue(), Math::max);
                    if (isArmor) {
                        armorMaxLevels.merge(e.getKey(), e.getValue(), Math::max);
                        armorLevels.merge(e.getKey(), e.getValue(), Integer::sum);
                    }
                }
            }
        }

        public int getLevel(Enchantment ench) {
            return ench == null ? 0 : levels.getOrDefault(ench, 0);
        }

        public int getArmorLevel(Enchantment ench) {
            return ench == null ? 0 : armorMaxLevels.getOrDefault(ench, 0);
        }

        public int getArmorSum(Enchantment ench) {
            return ench == null ? 0 : armorLevels.getOrDefault(ench, 0);
        }
    }
}
