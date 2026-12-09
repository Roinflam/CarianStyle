package pers.roinflam.carianstyle.fabric.mixin.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pers.roinflam.carianstyle.fabric.platform.CarianEntityData;

// 写法同 Forge 的 getPersistentData：用到时才建，读档时存档里没有这个键就保留现有的。
// 换维度时数据随 NBT 跟着走；死亡重生、从末地回来时新玩家对象不读旧玩家的 NBT，要保留的由换身复制监听自己拷，同 Forge。
@Mixin(Entity.class)
public abstract class FabricEntityPersistentDataMixin implements CarianEntityData {

    @Unique
    private static final String CARIANSTYLE_DATA_KEY = "CarianStyleData";

    @Unique
    private CompoundTag carianstyle$persistentData;

    @Override
    public CompoundTag carianstyle$getPersistentData() {
        if (carianstyle$persistentData == null) {
            carianstyle$persistentData = new CompoundTag();
        }
        return carianstyle$persistentData;
    }

    @Inject(method = "saveWithoutId", at = @At("HEAD"))
    private void carianstyle$savePersistentData(CompoundTag tag, CallbackInfoReturnable<CompoundTag> cir) {
        if (carianstyle$persistentData != null) {
            tag.put(CARIANSTYLE_DATA_KEY, carianstyle$persistentData.copy());
        }
    }

    @Inject(method = "load", at = @At("HEAD"))
    private void carianstyle$loadPersistentData(CompoundTag tag, CallbackInfo ci) {
        if (tag.contains(CARIANSTYLE_DATA_KEY, Tag.TAG_COMPOUND)) {
            carianstyle$persistentData = tag.getCompound(CARIANSTYLE_DATA_KEY);
        }
    }
}
