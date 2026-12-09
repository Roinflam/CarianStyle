package pers.roinflam.carianstyle.dynamicattr;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import pers.roinflam.carianstyle.bus.SubscribeEvent;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.LivingTickEvent;
import pers.roinflam.carianstyle.event.PlayerTickEvent;

// 等级相同的重复 apply 只刷新时长：隐身、星律加速这类每 tick 都在 apply，修正器数值只由等级决定，拆了重装白白下发属性包、反复注册监听，
// 还会触发 onRemoved / onApplied 把隐身的移除、添加广播给同维度所有玩家，客户端隐身跟着闪。
// 时长取 max(旧, 新)，和走 shouldOverride 的结果一样。
// has / getAmplifier / apply 战斗里调得很频繁，用普通循环不用 stream，省掉每次的分配。
@EventBusSubscriber
public class DynamicAttributeManager {

    private static final String NAMESPACE = "carianstyle:dynamic_attribute:";

    // value 的 ArrayList 不是线程安全的，只能在服务端主线程里动
    private static final Map<UUID, List<DynamicAttributeInstance>> ENTITY_ATTRIBUTES = new ConcurrentHashMap<>();

    public static void apply(@Nonnull LivingEntity entity, @Nonnull DynamicAttributeInstance instance) {
        UUID entityId = entity.getUUID();
        List<DynamicAttributeInstance> instances = ENTITY_ATTRIBUTES.computeIfAbsent(entityId, k -> new ArrayList<>());

        DynamicAttributeInstance existing = null;
        for (int i = 0; i < instances.size(); i++) {
            DynamicAttributeInstance candidate = instances.get(i);
            if (candidate.getAttribute().equals(instance.getAttribute())) {
                existing = candidate;
                break;
            }
        }

        if (existing != null) {
            // 等级相同时修正器数值不变，只刷新时长，不走移除修正器、注销处理器、onRemoved / onApplied 那一套；
            // 时长取 max，和走覆盖判定的结果一样。
            if (instance.getAmplifier() == existing.getAmplifier()) {
                existing.refresh(Math.max(existing.getDuration(), instance.getDuration()));
                return;
            }

            if (instance.shouldOverride(existing)) {
                remove(entity, existing);
                instances.remove(existing);
            } else {
                existing.refresh(Math.max(existing.getDuration(), instance.getDuration()));
                return;
            }
        }

        instances.add(instance);
        applyModifiers(entity, instance);

        instance.getAttribute().triggerOnApplied(entity);
    }

    public static void remove(@Nonnull LivingEntity entity, @Nonnull DynamicAttribute attribute) {
        UUID entityId = entity.getUUID();
        List<DynamicAttributeInstance> instances = ENTITY_ATTRIBUTES.get(entityId);
        if (instances == null) return;

        for (int i = 0; i < instances.size(); i++) {
            DynamicAttributeInstance instance = instances.get(i);
            if (!instance.getAttribute().equals(attribute)) {
                continue;
            }

            removeModifiers(entity, instance);

            attribute.triggerOnRemoved(entity);

            instances.remove(i);
            return;
        }
    }

    private static void remove(@Nonnull LivingEntity entity, @Nonnull DynamicAttributeInstance instance) {
        removeModifiers(entity, instance);

        instance.getAttribute().triggerOnRemoved(entity);

        UUID entityId = entity.getUUID();
        List<DynamicAttributeInstance> instances = ENTITY_ATTRIBUTES.get(entityId);
        if (instances != null) {
            instances.remove(instance);
        }
    }

    public static boolean has(@Nonnull LivingEntity entity, @Nonnull DynamicAttribute attribute) {
        List<DynamicAttributeInstance> instances = ENTITY_ATTRIBUTES.get(entity.getUUID());
        if (instances == null) return false;

        for (int i = 0; i < instances.size(); i++) {
            if (instances.get(i).getAttribute().equals(attribute)) {
                return true;
            }
        }
        return false;
    }

    public static int getAmplifier(@Nonnull LivingEntity entity, @Nonnull DynamicAttribute attribute) {
        List<DynamicAttributeInstance> instances = ENTITY_ATTRIBUTES.get(entity.getUUID());
        if (instances == null) return -1;

        for (int i = 0; i < instances.size(); i++) {
            DynamicAttributeInstance instance = instances.get(i);
            if (instance.getAttribute().equals(attribute)) {
                return instance.getAmplifier();
            }
        }
        return -1;
    }

    @Nullable
    public static List<DynamicAttributeInstance> getInstances(@Nonnull LivingEntity entity) {
        return ENTITY_ATTRIBUTES.get(entity.getUUID());
    }

    public static void clearAll(@Nonnull LivingEntity entity) {
        UUID entityId = entity.getUUID();
        List<DynamicAttributeInstance> instances = ENTITY_ATTRIBUTES.remove(entityId);
        if (instances != null) {
            List<DynamicAttributeInstance> snapshot = new ArrayList<>(instances);
            for (DynamicAttributeInstance instance : snapshot) {
                removeModifiers(entity, instance);
                instance.getAttribute().triggerOnRemoved(entity);
            }
        }
    }

    private static void applyModifiers(@Nonnull LivingEntity entity, @Nonnull DynamicAttributeInstance instance) {
        DynamicAttribute attribute = instance.getAttribute();

        for (Map.Entry<Attribute, DynamicAttribute.ModifierConfig> entry : attribute.getModifierConfigs().entrySet()) {
            Attribute targetAttr = entry.getKey();
            DynamicAttribute.ModifierConfig config = entry.getValue();

            AttributeInstance attrInstance = entity.getAttribute(targetAttr);
            if (attrInstance == null) continue;

            UUID modifierId = getModifierUUID(attribute.getRegistryName(), targetAttr);

            AttributeModifier oldModifier = attrInstance.getModifier(modifierId);
            if (oldModifier != null) {
                attrInstance.removeModifier(oldModifier);
            }

            double finalValue = config.calculate(instance.getAmplifier());

            AttributeModifier newModifier = new AttributeModifier(
                    modifierId,
                    "DynamicAttribute:" + attribute.getRegistryName(),
                    finalValue,
                    config.operation
            );

            attrInstance.addPermanentModifier(newModifier);
        }
    }

    private static void removeModifiers(@Nonnull LivingEntity entity, @Nonnull DynamicAttributeInstance instance) {
        DynamicAttribute attribute = instance.getAttribute();

        for (Attribute targetAttr : attribute.getModifierConfigs().keySet()) {
            AttributeInstance attrInstance = entity.getAttribute(targetAttr);
            if (attrInstance == null) continue;

            UUID modifierId = getModifierUUID(attribute.getRegistryName(), targetAttr);
            AttributeModifier modifier = attrInstance.getModifier(modifierId);

            if (modifier != null) {
                attrInstance.removeModifier(modifier);
            }
        }
    }

    // UUID 由属性名和目标属性名算出来，重启后不变
    private static UUID getModifierUUID(String attributeName, Attribute targetAttr) {
        String fullName = NAMESPACE + attributeName + ":" + targetAttr.getDescriptionId();
        return UUID.nameUUIDFromBytes(fullName.getBytes(StandardCharsets.UTF_8));
    }

    // order = -1：动态属性计时排在本档前面（圣域、碎步钉在前面，它仍要在它们之前）
    @SubscribeEvent(order = -1)
    public static void onPlayerTick(PlayerTickEvent.Pre event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }

        processEntityTick(event.getEntity());
    }

    // LivingTickEvent 对加载区块里所有生物都触发，有动态属性的通常没几个，先用 isEmpty / containsKey 快速退出
    @SubscribeEvent
    public static void onLivingTick(LivingTickEvent event) {
        LivingEntity entity = event.getEntity();

        if (entity.level().isClientSide() || entity instanceof net.minecraft.world.entity.player.Player) {
            return;
        }

        if (ENTITY_ATTRIBUTES.isEmpty()) {
            return;
        }

        if (!ENTITY_ATTRIBUTES.containsKey(entity.getUUID())) {
            return;
        }

        processEntityTick(entity);
    }

    private static void processEntityTick(LivingEntity entity) {
        UUID entityId = entity.getUUID();
        List<DynamicAttributeInstance> instances = ENTITY_ATTRIBUTES.get(entityId);

        if (instances == null || instances.isEmpty()) return;

        Iterator<DynamicAttributeInstance> iterator = instances.iterator();
        while (iterator.hasNext()) {
            DynamicAttributeInstance instance = iterator.next();

            if (instance.tick(1)) {
                iterator.remove();
                removeModifiers(entity, instance);
                instance.getAttribute().triggerOnRemoved(entity);
                continue;
            }

            if (instance.shouldTriggerTick()) {
                DynamicAttribute.EffectCallback onTick = instance.getAttribute().getOnTickCallback();
                if (onTick != null) {
                    try {
                        EffectContext context = new EffectContext(
                                entity,
                                instance,
                                instance.calculateTotalTicks(),
                                instance.getTotalTicksTriggered()
                        );
                        onTick.accept(context);
                    } catch (Exception e) {
                        System.err.println("动态属性tick异常: " + instance.getAttribute().getRegistryName());
                        e.printStackTrace();
                    }
                }
            }
        }

        if (instances.isEmpty()) {
            ENTITY_ATTRIBUTES.remove(entityId);
        }
    }

    public static void onEntityRemove(@Nonnull LivingEntity entity) {
        clearAll(entity);
    }
}
