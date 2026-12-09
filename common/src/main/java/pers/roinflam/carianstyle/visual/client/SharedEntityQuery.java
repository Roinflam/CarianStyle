package pers.roinflam.carianstyle.visual.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.entity.projectile.EntityGlintblades;

import javax.annotation.Nonnull;
import java.util.Collections;
import java.util.List;

// 各实体特效渲染器共用这一份每帧查询，条件只放宽到存活生物，各自在循环里再筛：贵的是按 AABB 遍历分区和相交测试，跟筛选条件无关。
// 辉剑不是 LivingEntity，单开一份缓存；非生物目标只有这一种，所以没做成泛型。
public final class SharedEntityQuery {

    // 不能小于任何使用方渲染器的 CULL，调大哪个渲染器的 CULL 要一起调
    public static final double QUERY_RANGE = 48.0;

    // 巨剑阵的剑 size 可达 7.5，要比生物那份更早开始画，不然飞到眼前才凭空出现；不能小于 GlintbladesEffectRenderer.CULL
    public static final double PROJECTILE_QUERY_RANGE = 64.0;

    private static int cachedFrameId = -1;

    private static List<LivingEntity> cached = Collections.emptyList();

    private static int cachedBladeFrameId = -1;

    private static List<EntityGlintblades> cachedBlades = Collections.emptyList();

    private SharedEntityQuery() {
    }

    // 返回的列表各渲染器共用，不要改；方盒查询角上会超出半径，调用方要再按平方距离裁一次
    @Nonnull
    public static List<LivingEntity> livingEntitiesNearCamera(@Nonnull Minecraft mc, @Nonnull Vec3 cam) {
        int frame = VisualBatch.frameId();
        if (frame == cachedFrameId) {
            return cached;
        }
        cachedFrameId = frame;

        if (mc.level == null) {
            cached = Collections.emptyList();
            return cached;
        }

        AABB box = new AABB(
                cam.x - QUERY_RANGE, cam.y - QUERY_RANGE, cam.z - QUERY_RANGE,
                cam.x + QUERY_RANGE, cam.y + QUERY_RANGE, cam.z + QUERY_RANGE
        );
        cached = mc.level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive);
        return cached;
    }

    // 返回的列表共用，不要改；方盒查询角上会超出半径，调用方要再按平方距离裁一次
    @Nonnull
    public static List<EntityGlintblades> glintbladesNearCamera(@Nonnull Minecraft mc, @Nonnull Vec3 cam) {
        int frame = VisualBatch.frameId();
        if (frame == cachedBladeFrameId) {
            return cachedBlades;
        }
        cachedBladeFrameId = frame;

        if (mc.level == null) {
            cachedBlades = Collections.emptyList();
            return cachedBlades;
        }

        AABB box = new AABB(
                cam.x - PROJECTILE_QUERY_RANGE, cam.y - PROJECTILE_QUERY_RANGE, cam.z - PROJECTILE_QUERY_RANGE,
                cam.x + PROJECTILE_QUERY_RANGE, cam.y + PROJECTILE_QUERY_RANGE, cam.z + PROJECTILE_QUERY_RANGE
        );
        cachedBlades = mc.level.getEntitiesOfClass(EntityGlintblades.class, box, e -> !e.isRemoved());
        return cachedBlades;
    }

    public static void clear() {
        cachedFrameId = -1;
        cached = Collections.emptyList();
        cachedBladeFrameId = -1;
        cachedBlades = Collections.emptyList();
    }
}
