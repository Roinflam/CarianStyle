package pers.roinflam.carianstyle.utils;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.mixin.accessor.LivingEntityAccessor;
import pers.roinflam.carianstyle.utils.util.LogUtil;

import javax.annotation.Nonnull;

// 名字还叫 ReflectionCache，其实不反射了：SRG 名只有 Forge 运行期认，Fabric 是 intermediary 名，所以走访问器 mixin。
// 对外签名和不可用时返回 -1 / false / 0 的约定留着，调用方不用改；访问器挂载时就定了，各「是否可用」恒为 true。
public class ReflectionCache {

    private static LivingEntityAccessor accessor(@Nonnull LivingEntity livingEntity) {
        return (LivingEntityAccessor) livingEntity;
    }

    public static void setJumpTicks(@Nonnull LivingEntity livingEntity, int ticks) {
        accessor(livingEntity).carianstyle$setNoJumpDelay(ticks);
    }

    public static int getJumpTicks(@Nonnull LivingEntity livingEntity) {
        return accessor(livingEntity).carianstyle$getNoJumpDelay();
    }

    public static int getUseItemRemaining(@Nonnull LivingEntity livingEntity) {
        return accessor(livingEntity).carianstyle$getUseItemRemaining();
    }

    public static void setUseItemRemaining(@Nonnull LivingEntity livingEntity, int ticks) {
        accessor(livingEntity).carianstyle$setUseItemRemaining(Math.max(0, ticks));
    }

    public static boolean reduceUseItemRemaining(@Nonnull LivingEntity livingEntity, int ticksToReduce) {
        LivingEntityAccessor acc = accessor(livingEntity);
        acc.carianstyle$setUseItemRemaining(Math.max(0, acc.carianstyle$getUseItemRemaining() - ticksToReduce));
        return true;
    }

    public static boolean invokeUpdatingUsingItem(@Nonnull LivingEntity livingEntity) {
        try {
            accessor(livingEntity).carianstyle$updatingUsingItem();
            return true;
        } catch (Exception e) {
            LogUtil.error("调用 updatingUsingItem 失败: " + livingEntity.getName().getString(), e);
        }
        return false;
    }

    public static EntityDataAccessor<Float> getDataHealthId() {
        return LivingEntityAccessor.carianstyle$getDataHealthId();
    }

    public static boolean isNoJumpDelayAvailable() {
        return true;
    }

    public static boolean isUseItemRemainingAvailable() {
        return true;
    }

    public static boolean isUpdatingUsingItemAvailable() {
        return true;
    }

    public static boolean isDataHealthIdAvailable() {
        return true;
    }
}