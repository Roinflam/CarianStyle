package pers.roinflam.carianstyle.utils.util;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.utils.Reference;

import javax.annotation.Nonnull;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

// 标签之外再看身上有没有正在显示的服务端 BOSS 血条，兜住没打标签、或标签放在 1.21 才认的 tags/entity_type/ 下的模组。
// 血条要看可见，不能只看字段在不在：有的 NPC 模组每个 NPC 都带一条默认隐藏的 BOSS 血条，打开显示了才是真当 BOSS 用。
public final class BossUtil {

    public static final TagKey<EntityType<?>> BOSSES =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation(Reference.MOD_ID, "bosses"));

    public static final TagKey<EntityType<?>> NOT_BOSSES =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation(Reference.MOD_ID, "not_bosses"));

    private static final ClassValue<List<Field>> BOSS_EVENT_FIELDS = new ClassValue<>() {
        @Override
        protected List<Field> computeValue(@Nonnull Class<?> type) {
            List<Field> fields = new ArrayList<>();
            for (Class<?> current = type; current != null && LivingEntity.class.isAssignableFrom(current);
                 current = current.getSuperclass()) {
                Field[] declared;
                try {
                    declared = current.getDeclaredFields();
                } catch (LinkageError | RuntimeException e) {
                    // 字段类型引用了没装的模组类之类，整个类跳过
                    continue;
                }
                for (Field field : declared) {
                    if (Modifier.isStatic(field.getModifiers())
                            || !ServerBossEvent.class.isAssignableFrom(field.getType())) {
                        continue;
                    }
                    try {
                        if (field.trySetAccessible()) {
                            fields.add(field);
                        }
                    } catch (LinkageError | RuntimeException ignored) {
                        // 拿不到就不看这个字段
                    }
                }
            }
            return List.copyOf(fields);
        }
    };

    private BossUtil() {
    }

    public static boolean isBoss(@Nonnull LivingEntity entity) {
        EntityType<?> type = entity.getType();
        if (type.is(NOT_BOSSES)) {
            return false;
        }
        if (type.is(BOSSES)) {
            return true;
        }
        return hasVisibleBossBar(entity);
    }

    public static boolean hasVisibleBossBar(@Nonnull LivingEntity entity) {
        for (Field field : BOSS_EVENT_FIELDS.get(entity.getClass())) {
            try {
                if (field.get(entity) instanceof ServerBossEvent bossEvent && bossEvent.isVisible()) {
                    return true;
                }
            } catch (IllegalAccessException | LinkageError | RuntimeException ignored) {
                // 读不到就跳过这个字段
            }
        }
        return false;
    }
}
