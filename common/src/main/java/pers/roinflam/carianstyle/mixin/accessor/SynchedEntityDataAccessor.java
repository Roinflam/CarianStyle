package pers.roinflam.carianstyle.mixin.accessor;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.network.syncher.SynchedEntityData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// 1.20.1 这个字段是 Int2ObjectMap，1.21.1 换成了按 id 下标的数组，两个版本这里不一样
@Mixin(SynchedEntityData.class)
public interface SynchedEntityDataAccessor {

    @Accessor("itemsById")
    Int2ObjectMap<SynchedEntityData.DataItem<?>> carianstyle$getItemsById();
}
