package pers.roinflam.carianstyle.utils.util;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

public class EntityUtil {

    // 圆柱判定：精确坐标、水平圆、垂直 ±range；多轴的那几个重载还是盒形
    @Nonnull
    public static <T extends Entity> List<T> getNearbyEntities(
            @Nonnull Class<T> clazz,
            @Nonnull Entity entity,
            double range) {
        return getNearbyEntitiesCircular(clazz, entity, range, null);
    }

    @Nonnull
    public static <T extends Entity> List<T> getNearbyEntities(
            @Nonnull Class<T> clazz,
            @Nonnull Entity entity,
            double range,
            @Nullable Predicate<? super T> predicate) {
        return getNearbyEntitiesCircular(clazz, entity, range, predicate);
    }

    // 只在服务端有效，客户端返回空列表；不排除中心实体本身，和 getEntitiesOfClass 一致
    @Nonnull
    public static <T extends Entity> List<T> getNearbyEntitiesCircular(
            @Nonnull Class<T> clazz,
            @Nonnull Entity entity,
            double radius,
            @Nullable Predicate<? super T> predicate) {
        Level level = entity.level();
        if (level.isClientSide) {
            return Collections.emptyList();
        }

        final double centerX = entity.getX();
        final double centerY = entity.getY();
        final double centerZ = entity.getZ();
        final double radiusSqr = radius * radius;

        AABB box = new AABB(
                centerX - radius, centerY - radius, centerZ - radius,
                centerX + radius, centerY + radius, centerZ + radius
        );

        Predicate<T> circleFilter = candidate -> {
            double dx = candidate.getX() - centerX;
            double dz = candidate.getZ() - centerZ;
            if (dx * dx + dz * dz > radiusSqr) {
                return false;
            }
            if (Math.abs(candidate.getY() - centerY) > radius) {
                return false;
            }
            return predicate == null || predicate.test(candidate);
        };

        return level.getEntitiesOfClass(clazz, box, circleFilter);
    }

    @Nonnull
    public static <T extends Entity> List<T> getNearbyEntities(
            @Nonnull Class<T> clazz,
            @Nonnull Entity entity,
            double width,
            double height,
            @Nullable Predicate<? super T> predicate) {
        return getNearbyEntities(clazz, entity, width, width, height, predicate);
    }

    @Nonnull
    public static <T extends Entity> List<T> getNearbyEntities(
            @Nonnull Class<T> clazz,
            @Nonnull Entity entity,
            double x,
            double z,
            double y,
            @Nullable Predicate<? super T> predicate) {
        return getNearbyEntities(clazz, entity.level(), entity.blockPosition(), x, z, y, predicate);
    }

    @Nonnull
    public static <T extends Entity> List<T> getNearbyEntities(
            @Nonnull Class<T> clazz,
            @Nonnull Level level,
            @Nonnull BlockPos blockPos,
            double x,
            double z,
            double y,
            @Nullable Predicate<? super T> predicate) {
        if (level.isClientSide) {
            return Collections.emptyList();
        }

        AABB aabb = new AABB(
                blockPos.getX() - x, blockPos.getY() - y, blockPos.getZ() - z,
                blockPos.getX() + x, blockPos.getY() + y, blockPos.getZ() + z
        );

        if (predicate == null) {
            return level.getEntitiesOfClass(clazz, aabb);
        } else {
            return level.getEntitiesOfClass(clazz, aabb, predicate);
        }
    }
}
