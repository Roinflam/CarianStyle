package pers.roinflam.carianstyle.annotation.registry;

import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.init.CarianStyleEnchantments;
import pers.roinflam.carianstyle.scan.ScanIndex;
import pers.roinflam.carianstyle.utils.util.LogUtil;

import java.lang.reflect.Constructor;
import java.util.*;

public class EnchantmentRegistry {

    private static final Map<String, Enchantment> REGISTERED_ENCHANTMENTS = new HashMap<>();
    private static final Map<Class<?>, Enchantment> CLASS_TO_INSTANCE = new HashMap<>();
    private static final List<EnchantmentRegistration> ALL_REGISTRATIONS = new ArrayList<>();

    // 清单在构建时按类名排好序，注册顺序跟着它；存档和网络都按字符串 id，顺序不影响。
    // 要在平台的注册时机之前调完。
    public static void loadFromIndex() {
        LogUtil.info("卡利亚式附魔 - 开始按附魔清单注册附魔");
        long startTime = System.currentTimeMillis();

        try {
            List<String> classNames = ScanIndex.enchantmentClasses();

            int scannedCount = classNames.size();
            int registeredCount = 0;

            LogUtil.debug("卡利亚式附魔 - 找到 %d 个带注解的类", scannedCount);

            for (String className : classNames) {
                try {
                    LogUtil.debug("卡利亚式附魔 - 处理类：%s", className);

                    Class<?> clazz = Class.forName(className);

                    if (!EnchantmentBase.class.isAssignableFrom(clazz)) {
                        LogUtil.warn("卡利亚式附魔 - 类 %s 不是EnchantmentBase的子类", className);
                        continue;
                    }

                    if (clazz.isInterface() || java.lang.reflect.Modifier.isAbstract(clazz.getModifiers())) {
                        LogUtil.warn("卡利亚式附魔 - 类 %s 是抽象类或接口", className);
                        continue;
                    }

                    @SuppressWarnings("unchecked")
                    Class<? extends EnchantmentBase> enchantmentClass = (Class<? extends EnchantmentBase>) clazz;

                    if (registerSingle(enchantmentClass)) {
                        registeredCount++;
                    }

                } catch (ClassNotFoundException e) {
                    LogUtil.error("卡利亚式附魔 - 无法加载类：%s", e, className);
                } catch (Exception e) {
                    LogUtil.error("卡利亚式附魔 - 处理类时出错：%s", e, className);
                }
            }

            long endTime = System.currentTimeMillis();
            LogUtil.info("卡利亚式附魔 - 清单读取完成，清单里 %d 个类，注册了 %d 个附魔，耗时 %d 毫秒",
                    scannedCount, registeredCount, endTime - startTime);

        } catch (Exception e) {
            LogUtil.error("卡利亚式附魔 - 扫描过程发生错误", e);
            throw new RuntimeException("附魔自动注册失败", e);
        }
    }

    private static boolean registerSingle(@NotNull Class<? extends EnchantmentBase> enchantmentClass) {
        try {
            AutoRegisterEnchantment annotation = enchantmentClass.getAnnotation(AutoRegisterEnchantment.class);
            if (annotation == null) {
                LogUtil.warn("卡利亚式附魔 - 类 %s 没有AutoRegisterEnchantment注解", enchantmentClass.getSimpleName());
                return false;
            }

            LogUtil.debug("卡利亚式附魔 - 正在注册：%s", annotation.id());

            EnchantmentCategory category = resolveEnchantmentCategory(annotation);

            Enchantment enchantment = createEnchantmentInstance(enchantmentClass, annotation, category);

            CarianStyleEnchantments.registerEnchantment(annotation.id(), enchantment);

            REGISTERED_ENCHANTMENTS.put(annotation.id(), enchantment);
            CLASS_TO_INSTANCE.put(enchantmentClass, enchantment);

            EnchantmentRegistration registration = new EnchantmentRegistration(enchantmentClass, enchantment, annotation);
            ALL_REGISTRATIONS.add(registration);

            addToCategory(registration);

            LogUtil.debug("卡利亚式附魔 - %s 注册成功", annotation.id());

            return true;

        } catch (Exception e) {
            LogUtil.error("卡利亚式附魔 - 注册失败：%s", e, enchantmentClass.getSimpleName());
            return false;
        }
    }

    private static EnchantmentCategory resolveEnchantmentCategory(@NotNull AutoRegisterEnchantment annotation) {
        String customType = annotation.customType();

        if (customType != null && !customType.isEmpty()) {
            EnchantmentCategory category = CarianStyleEnchantments.getCustomEnchantmentCategory(customType);

            if (category == null) {
                throw new IllegalArgumentException(
                        String.format("未知的自定义附魔类型: %s (附魔ID: %s)。" +
                                        "可用类型: SHIELD, ARMS, PICKAXE",
                                customType, annotation.id())
                );
            }

            LogUtil.debug("卡利亚式附魔 - 使用自定义类型：%s -> %s", customType, category);
            return category;
        }

        EnchantmentCategory category = annotation.type().vanilla();
        LogUtil.debug("卡利亚式附魔 - 使用原版类型：%s", category);
        return category;
    }

    private static Enchantment createEnchantmentInstance(
            @NotNull Class<? extends EnchantmentBase> enchantmentClass,
            @NotNull AutoRegisterEnchantment annotation,
            @NotNull EnchantmentCategory category
    ) throws Exception {

        try {
            Constructor<? extends EnchantmentBase> constructor = enchantmentClass.getDeclaredConstructor();
            constructor.setAccessible(true);
            Enchantment enchantment = constructor.newInstance();

            LogUtil.debug("卡利亚式附魔 - 使用无参构造函数创建：%s", enchantmentClass.getSimpleName());

            return enchantment;

        } catch (NoSuchMethodException e) {
            LogUtil.debug("卡利亚式附魔 - 类 %s 没有无参构造函数，尝试其他构造函数", enchantmentClass.getSimpleName());
        }

        try {
            Constructor<? extends EnchantmentBase> constructor = enchantmentClass.getDeclaredConstructor(
                    EnchantmentCategory.class,
                    net.minecraft.world.entity.EquipmentSlot[].class
            );
            constructor.setAccessible(true);

            EnchantSlot[] declared = annotation.slots();
            net.minecraft.world.entity.EquipmentSlot[] slots = new net.minecraft.world.entity.EquipmentSlot[declared.length];
            for (int i = 0; i < declared.length; i++) {
                slots[i] = declared[i].vanilla();
            }
            Enchantment enchantment = constructor.newInstance(category, slots);
            LogUtil.debug("卡利亚式附魔 - 使用 (EnchantmentCategory, EquipmentSlot[]) 构造函数创建：%s",
                    enchantmentClass.getSimpleName());

            return enchantment;

        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(
                    String.format("附魔类 %s 必须提供以下构造函数之一：\n" +
                                    "1. 无参构造函数\n" +
                                    "2. (EnchantmentCategory, EquipmentSlot[]) 构造函数",
                            enchantmentClass.getSimpleName())
            );
        }
    }

    private static void addToCategory(@NotNull EnchantmentRegistration registration) {
        pers.roinflam.carianstyle.annotation.EnchantmentCategory category = registration.annotation.category();
        Enchantment enchantment = registration.enchantment;

        switch (category) {
            case COMBAT_SKILL:
                CarianStyleEnchantments.COMBAT_SKILL.add(enchantment);
                break;
            case RECOLLECT:
                CarianStyleEnchantments.RECOLLECT.add(enchantment);
                break;
            case LAW:
                CarianStyleEnchantments.LAW.add(enchantment);
                break;
            case DEAD:
                CarianStyleEnchantments.DEAD.add(enchantment);
                break;
            case GENERAL:
                break;
        }
    }

    @Nullable
    public static Enchantment getEnchantment(@NotNull String id) {
        return REGISTERED_ENCHANTMENTS.get(id);
    }

    @Nullable
    public static Enchantment getEnchantmentByClass(@NotNull Class<? extends EnchantmentBase> clazz) {
        return CLASS_TO_INSTANCE.get(clazz);
    }

    @NotNull
    public static Set<String> getAllEnchantmentIds() {
        return Collections.unmodifiableSet(REGISTERED_ENCHANTMENTS.keySet());
    }

    private static class EnchantmentRegistration {
        final Class<?> enchantmentClass;
        final Enchantment enchantment;
        final AutoRegisterEnchantment annotation;

        EnchantmentRegistration(Class<?> enchantmentClass, Enchantment enchantment, AutoRegisterEnchantment annotation) {
            this.enchantmentClass = enchantmentClass;
            this.enchantment = enchantment;
            this.annotation = annotation;
        }
    }
}