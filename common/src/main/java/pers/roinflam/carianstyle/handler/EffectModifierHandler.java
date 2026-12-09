package pers.roinflam.carianstyle.handler;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.event.ServerStoppedEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentEventHandler;
import pers.roinflam.carianstyle.base.enchantment.EquipmentStamp;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.api.IEffectModifier;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.ServerTickEvent;

// 按实体缓存装备上的 IEffectModifier 附魔：这里挂在 addEffect 方法头，饰品每 tick 续 buff，逐件 getEnchantments 解析 NBT 很贵
// 扫描顺序不能改（先 getArmorSlots 再 getHandSlots）：三个 modifyEffect 不可交换，HashSet 同桶时按插入顺序迭代
// 命中要求物品对象逐个引用相同、空 / 非空相同、附魔列表标签对象和长度相同；原地换掉列表里已有的一条会漏，到 MAX_AGE_TICKS 重扫恢复
// 可能被异步线程调到（混合端对非主线程只跳过 Bukkit 事件），缓存读写都在 CACHE_LOCK 内；出任何异常都退回原始扫描
@EventBusSubscriber
public class EffectModifierHandler {

    // 兜底原地改附魔列表这种比对不出来的改动
    private static final int MAX_AGE_TICKS = 20;

    // 不用 level.getGameTime()：各世界的 gameTime 不一定相同，插件建的世界有自己的
    private static volatile long serverTick = 0L;

    // 锁内只做表操作，物品、附魔读取放锁外，免得持锁时回调进别的模组
    private static final Object CACHE_LOCK = new Object();

    // Entity 的 equals/hashCode 按 id，id 相同的两个对象会共用一格；不影响正确性，命中还要求物品对象逐个引用相同
    private static final Map<LivingEntity, EquipmentSnapshot> CACHE = new WeakHashMap<>();

    // 创建后不再修改，只在锁内发布，锁外可以安全读
    private static final class EquipmentSnapshot {
        final ItemStack[] equipment;
        final long emptyMask;
        final EquipmentStamp[] stamps;
        final long createdTick;
        final Set<IEffectModifier> modifiers;

        EquipmentSnapshot(ItemStack[] equipment, long emptyMask, EquipmentStamp[] stamps, long createdTick,
                          Set<IEffectModifier> modifiers) {
            this.equipment = equipment;
            this.emptyMask = emptyMask;
            this.stamps = stamps;
            this.createdTick = createdTick;
            this.modifiers = modifiers;
        }

        boolean expired(long now) {
            long age = now - createdTick;
            return age < 0 || age >= MAX_AGE_TICKS;
        }

        boolean matches(ItemStack[] current, long currentEmptyMask, long now) {
            if (expired(now) || this.equipment.length != current.length || this.emptyMask != currentEmptyMask) {
                return false;
            }
            for (int i = 0; i < current.length; i++) {
                if (this.equipment[i] != current[i]) {
                    return false;
                }
            }
            for (int i = 0; i < current.length; i++) {
                if (!this.stamps[i].matches(current[i])) {
                    return false;
                }
            }
            return true;
        }
    }

    public static MobEffectInstance handleEffectModification(@NotNull LivingEntity entity,
                                                             @NotNull MobEffectInstance effectInstance) {
        if (entity.level().isClientSide) {
            return effectInstance;
        }

        // CraftBukkit 系服务端药水 tick 期间这次只入队，重放时会再从方法头进来，交给那次改，不然会改两次
        if (BukkitTickingEffectsProbe.isTickingEffects(entity)) {
            return effectInstance;
        }

        Set<IEffectModifier> modifiers;
        try {
            modifiers = resolveModifiers(entity);
        } catch (Throwable t) {
            // 出意外就退回原始扫描；异常本来就来自扫描的话这里会再抛一次
            modifiers = collectModifiers(captureEquipment(entity));
        }

        if (modifiers.isEmpty()) {
            return effectInstance;
        }

        MobEffectInstance result = effectInstance;
        for (IEffectModifier modifier : modifiers) {
            // 等级不缓存，每次现算
            int level = modifier.getEnchantmentLevel(entity);

            if (level > 0) {
                MobEffectInstance modified = modifier.modifyEffect(entity, result, level);
                if (modified != null) {
                    result = modified;
                }
            }
        }

        return result;
    }

    private static Set<IEffectModifier> resolveModifiers(@NotNull LivingEntity entity) {
        long now = serverTick;
        ItemStack[] equipment = captureEquipment(entity);
        if (equipment.length > Long.SIZE) {
            // 空/非空状态用 long 位掩码记录；装备件数超过 64 的实体（不存在于原版，防御用）不走缓存
            return collectModifiers(equipment);
        }
        long emptyMask = emptyMask(equipment);

        EquipmentSnapshot cached;
        synchronized (CACHE_LOCK) {
            cached = CACHE.get(entity);
        }
        // 判命中要读物品标签，放在锁外（快照创建后不再修改，可以安全读）
        if (cached != null && cached.matches(equipment, emptyMask, now)) {
            return cached.modifiers;
        }

        // 先记判据再扫描：扫描读到的就是记下的这几个对象
        EquipmentStamp[] stamps = new EquipmentStamp[equipment.length];
        for (int i = 0; i < equipment.length; i++) {
            stamps[i] = new EquipmentStamp();
            stamps[i].update(equipment[i]);
        }
        Set<IEffectModifier> modifiers = collectModifiers(equipment);

        synchronized (CACHE_LOCK) {
            CACHE.put(entity, new EquipmentSnapshot(equipment, emptyMask, stamps, now, modifiers));
        }
        return modifiers;
    }

    @SubscribeEvent
    public static void onServerTick(@NotNull ServerTickEvent.Pre event) {
        long now = ++serverTick;
        if (now % MAX_AGE_TICKS == 0) {
            synchronized (CACHE_LOCK) {
                CACHE.values().removeIf(snapshot -> snapshot.expired(now));
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(@NotNull ServerStoppedEvent event) {
        synchronized (CACHE_LOCK) {
            CACHE.clear();
        }
    }

    // 不改用 getItemBySlot：模组实体可以各自覆写这两个 Iterable，逐槽取值不一定一样；槽位顺序还影响 HashSet 的迭代顺序
    private static ItemStack[] captureEquipment(@NotNull LivingEntity entity) {
        ItemStack[] buffer = new ItemStack[6];
        int size = 0;

        for (ItemStack armor : entity.getArmorSlots()) {
            if (size == buffer.length) {
                buffer = Arrays.copyOf(buffer, size * 2);
            }
            buffer[size++] = armor;
        }

        for (ItemStack hand : entity.getHandSlots()) {
            if (size == buffer.length) {
                buffer = Arrays.copyOf(buffer, size * 2);
            }
            buffer[size++] = hand;
        }

        return size == buffer.length ? buffer : Arrays.copyOf(buffer, size);
    }

    // 和 collectModifiers 跳过空物品的判断要一致
    private static long emptyMask(@NotNull ItemStack[] equipment) {
        long mask = 0L;
        for (int i = 0; i < equipment.length; i++) {
            if (equipment[i].isEmpty()) {
                mask |= 1L << i;
            }
        }
        return mask;
    }

    private static Set<IEffectModifier> collectModifiers(@NotNull ItemStack[] equipment) {
        Set<IEffectModifier> modifiers = null;

        for (ItemStack item : equipment) {
            if (item.isEmpty()) {
                continue;
            }

            // 附魔书里存的不算（见 EnchantmentEventHandler#ownEnchantments）
            Map<Enchantment, Integer> enchantments = EnchantmentEventHandler.ownEnchantments(item);
            for (Enchantment enchantment : enchantments.keySet()) {
                if (enchantment instanceof IEffectModifier) {
                    if (modifiers == null) {
                        modifiers = new HashSet<>();
                    }
                    modifiers.add((IEffectModifier) enchantment);
                }
            }
        }

        return modifiers == null ? Collections.emptySet() : modifiers;
    }
}