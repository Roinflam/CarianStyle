package pers.roinflam.carianstyle.mixin.accessor;

import net.minecraft.core.Holder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import org.jetbrains.annotations.Nullable;

// 原版这个构造器是 private，Forge / NeoForge 靠访问转换器放开，Fabric 没有，直接 new 编译不过；用 @Invoker 两个加载器同一写法
@Mixin(DamageSource.class)
public interface DamageSourceInvoker {

    @Invoker("<init>")
    static DamageSource carianstyle$create(Holder<DamageType> type, @Nullable Entity directEntity,
                                           @Nullable Entity causingEntity, @Nullable Vec3 sourcePosition) {
        throw new AssertionError();
    }
}
