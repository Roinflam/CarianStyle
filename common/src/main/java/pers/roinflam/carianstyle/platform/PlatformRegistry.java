package pers.roinflam.carianstyle.platform;

import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;

import java.util.function.Supplier;

// Forge 只能先声明、等注册事件再建对象，事件之前 get() 会抛异常；Fabric 当场注册。返回值只保证注册阶段结束后可用，声明时别取值。
// 同一注册表同一路径只能注册一次；注册阶段结束后再调会抛异常。
public interface PlatformRegistry {

    <R, T extends R> Supplier<T> register(ResourceKey<? extends Registry<R>> registry, String path,
                                          Supplier<T> factory);

}
