package pers.roinflam.carianstyle;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import pers.roinflam.carianstyle.init.CarianStyleBlockEntities;
import pers.roinflam.carianstyle.init.CarianStyleBlocks;
import pers.roinflam.carianstyle.init.CarianStyleEntity;
import pers.roinflam.carianstyle.init.CarianStyleItem;
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.platform.Services;
import pers.roinflam.carianstyle.utils.util.LogUtil;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

// 声明必须在平台的注册时机之前做完：有的平台到注册事件里统一注册，有的当场注册。
// 所以入口要显式调 bootstrap()，不能等第一次用到字段时才加载类，那时注册可能早就过去了。
// 触发顺序固定为方块 → 方块实体 → 实体 → 物品 → 效果；存档按字符串 id 存，不影响存档和联机，只是省得排查时多一个变量。
public final class CarianContent {

    private static final Map<ResourceKey<?>, Integer> DECLARED = new HashMap<>();

    private static boolean bootstrapped;

    private CarianContent() {
    }

    public static synchronized void bootstrap() {
        if (bootstrapped) {
            throw new IllegalStateException("注册内容已经声明过了");
        }
        bootstrapped = true;

        touch(CarianStyleBlocks.class);
        LogUtil.info("卡利亚式附魔 - 方块已声明：%d 项", declaredCount(Registries.BLOCK));

        touch(CarianStyleBlockEntities.class);
        LogUtil.info("卡利亚式附魔 - 方块实体已声明：%d 项", declaredCount(Registries.BLOCK_ENTITY_TYPE));

        touch(CarianStyleEntity.class);
        LogUtil.info("卡利亚式附魔 - 实体类型已声明：%d 项", declaredCount(Registries.ENTITY_TYPE));

        touch(CarianStyleItem.class);
        LogUtil.info("卡利亚式附魔 - 物品已声明：%d 项", declaredCount(Registries.ITEM));

        touch(CarianStylePotion.class);
        LogUtil.info("卡利亚式附魔 - 药水效果已声明：%d 项", declaredCount(Registries.MOB_EFFECT));
    }

    // 返回的 Supplier 要等注册完成后才能 get()
    public static <R, T extends R> Supplier<T> register(ResourceKey<? extends Registry<R>> registry, String path,
                                                       Supplier<T> factory) {
        count(registry);
        return Services.registry().register(registry, path, factory);
    }

    public static synchronized int declaredCount(ResourceKey<? extends Registry<?>> registry) {
        return DECLARED.getOrDefault(registry, 0);
    }

    public static boolean validate() {
        boolean valid = true;
        if (declaredCount(Registries.MOB_EFFECT) == 0) {
            LogUtil.error("卡利亚式附魔 - 错误：没有药水效果被注册");
            valid = false;
        }
        if (declaredCount(Registries.ENTITY_TYPE) == 0) {
            LogUtil.error("卡利亚式附魔 - 错误：没有实体被注册");
            valid = false;
        }
        return valid;
    }

    private static synchronized void count(ResourceKey<?> registry) {
        DECLARED.merge(registry, 1, Integer::sum);
    }

    private static void touch(Class<?> holderClass) {
        try {
            Class.forName(holderClass.getName(), true, holderClass.getClassLoader());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("加载注册类失败：" + holderClass.getName(), e);
        }
    }
}
