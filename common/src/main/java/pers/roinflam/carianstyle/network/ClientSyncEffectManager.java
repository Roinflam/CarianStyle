package pers.roinflam.carianstyle.network;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.platform.Services;

import javax.annotation.Nonnull;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.ServerTickEvent;

// 实体死亡时不触发 MobEffectEvent 的 Remove / Expired，玩家复活后网络 id 不变，定期重同步的剪枝也认不出来，所以死亡、复活、登出都要调 removeAllForEntity。
// 定期重同步跳过一直为空的序列号，但从有到无的那一轮要补发一次空包，不然丢了 REMOVE 包的残留永远修不掉。
// 切维度按 KNOWN_SERIALS 逐个发，新维度没有的发空包：实体 id 跨维度会重复，旧维度的残留会挂到新维度不相干的实体上。
@EventBusSubscriber
public class ClientSyncEffectManager {

    private static final Map<ResourceKey<Level>, Map<Integer, Set<Integer>>> SERVER_ACTIVATED_ENTITIES
            = new ConcurrentHashMap<>();

    private static final Map<ResourceKey<Level>, Set<Integer>> LAST_NON_EMPTY
            = new ConcurrentHashMap<>();

    // 不硬编码 1~11：加新的效果同步不用回来改，没用过的序列号也不发空包
    private static final Set<Integer> KNOWN_SERIALS = ConcurrentHashMap.newKeySet();

    private static int resyncCounter = 0;

    private static final int RESYNC_INTERVAL = 100;

    private static final IClientCacheProxy CLIENT_PROXY;

    static {
        CLIENT_PROXY = Services.platform().isClient()
                ? new ClientCacheProxyImpl()
                : new ServerCacheProxyImpl();
    }

    public static void addEntity(@Nonnull LivingEntity entity, int serialNumber) {
        if (entity.level().isClientSide) return;
        ResourceKey<Level> dimension = entity.level().dimension();
        int entityId = entity.getId();

        KNOWN_SERIALS.add(serialNumber);

        Map<Integer, Set<Integer>> dimMap = SERVER_ACTIVATED_ENTITIES
                .computeIfAbsent(dimension, k -> new ConcurrentHashMap<>());
        Set<Integer> entitySet = dimMap
                .computeIfAbsent(serialNumber, k -> ConcurrentHashMap.newKeySet());

        if (entitySet.add(entityId)) {
            broadcastDelta((ServerLevel) entity.level(), serialNumber,
                    ClientSyncEffectPacket.Action.ADD, entityId);
        }
    }

    public static void removeEntity(@Nonnull LivingEntity entity, int serialNumber) {
        if (entity.level().isClientSide) return;
        ResourceKey<Level> dimension = entity.level().dimension();
        int entityId = entity.getId();

        Map<Integer, Set<Integer>> dimMap = SERVER_ACTIVATED_ENTITIES.get(dimension);
        if (dimMap == null) return;
        Set<Integer> entitySet = dimMap.get(serialNumber);
        if (entitySet == null) return;

        if (entitySet.remove(entityId)) {
            broadcastDelta((ServerLevel) entity.level(), serialNumber,
                    ClientSyncEffectPacket.Action.REMOVE, entityId);
        }
    }

    // 只管当前维度：下界死、主世界复活这种，旧维度的残留由那边的定期重同步剪掉（getEntity 为 null）。
    // 不在集合里时是空操作，重复调安全，可以和 DynamicAttributeManager.clearAll 的移除回调叠着调。
    public static void removeAllForEntity(@Nonnull LivingEntity entity) {
        if (entity.level().isClientSide) return;

        Map<Integer, Set<Integer>> dimMap = SERVER_ACTIVATED_ENTITIES.get(entity.level().dimension());
        if (dimMap == null || dimMap.isEmpty()) return;

        ServerLevel level = (ServerLevel) entity.level();
        int entityId = entity.getId();

        for (Map.Entry<Integer, Set<Integer>> entry : dimMap.entrySet()) {
            if (entry.getValue().remove(entityId)) {
                PayloadSend.toDimension(level, ClientSyncEffectPacket.delta(
                        entry.getKey(), ClientSyncEffectPacket.Action.REMOVE, entityId));
            }
        }
    }

    private static void broadcastDelta(@Nonnull ServerLevel level, int serialNumber,
                                       ClientSyncEffectPacket.Action action, int entityId) {
        ClientSyncEffectPacket packet = ClientSyncEffectPacket.delta(serialNumber, action, entityId);
        PayloadSend.toDimension(level, packet);
    }

    public static void syncDimensionToPlayer(@Nonnull ServerPlayer player) {
        if (KNOWN_SERIALS.isEmpty()) {
            return;
        }

        ResourceKey<Level> dimension = player.level().dimension();
        Map<Integer, Set<Integer>> dimMap = SERVER_ACTIVATED_ENTITIES.get(dimension);

        for (int serialNumber : KNOWN_SERIALS) {
            Set<Integer> entityIds = (dimMap == null) ? null : dimMap.get(serialNumber);

            List<Integer> payload;
            if (entityIds == null || entityIds.isEmpty()) {
                // 发空包把客户端上旧维度的残留盖掉
                payload = Collections.emptyList();
            } else {
                entityIds.removeIf(id -> {
                    var e = player.level().getEntity(id);
                    return e == null || !e.isAlive();
                });
                payload = new ArrayList<>(entityIds);
            }

            ClientSyncEffectPacket packet = ClientSyncEffectPacket.fullSync(serialNumber, payload);
            PayloadSend.toPlayer(player, packet);
        }
    }

    // 这里的剪枝拦不住死亡后复活（id 不变、又活着），那种只能靠 removeAllForEntity 在死亡时清
    @SubscribeEvent
    public static void onServerTick(@Nonnull ServerTickEvent.Post event) {
        if (++resyncCounter < RESYNC_INTERVAL) return;
        resyncCounter = 0;

        for (Map.Entry<ResourceKey<Level>, Map<Integer, Set<Integer>>> dimEntry
                : SERVER_ACTIVATED_ENTITIES.entrySet()) {
            ServerLevel level = event.getServer().getLevel(dimEntry.getKey());
            if (level == null) continue;

            // 没人时连上轮非空的标记一起清，免得玩家回来后凭旧标记补发一堆空包
            if (level.players().isEmpty()) {
                LAST_NON_EMPTY.remove(dimEntry.getKey());
                continue;
            }

            Set<Integer> lastNonEmpty = LAST_NON_EMPTY
                    .computeIfAbsent(dimEntry.getKey(), k -> ConcurrentHashMap.newKeySet());

            Map<Integer, Set<Integer>> serialMap = dimEntry.getValue();
            for (Map.Entry<Integer, Set<Integer>> entry : serialMap.entrySet()) {
                int serialNumber = entry.getKey();
                Set<Integer> entityIds = entry.getValue();

                // 不能删：这是服务端集合不无限长下去的唯一出口
                entityIds.removeIf(id -> {
                    var e = level.getEntity(id);
                    return e == null || !e.isAlive();
                });

                if (entityIds.isEmpty()) {
                    if (!lastNonEmpty.remove(serialNumber)) {
                        continue;
                    }
                    // 刚变空的补一次空包，防 REMOVE 丢包后客户端一直残留
                } else {
                    lastNonEmpty.add(serialNumber);
                }

                ClientSyncEffectPacket packet = ClientSyncEffectPacket.fullSync(
                        serialNumber, new ArrayList<>(entityIds));
                PayloadSend.toDimension(level, packet);
            }
        }
    }

    public static void cleanupDimension(@Nonnull ServerLevel level, int serialNumber) {
        ResourceKey<Level> dimension = level.dimension();
        Map<Integer, Set<Integer>> dimMap = SERVER_ACTIVATED_ENTITIES.get(dimension);
        if (dimMap == null) return;
        Set<Integer> entityIds = dimMap.get(serialNumber);
        if (entityIds == null) return;
        entityIds.removeIf(id -> {
            var e = level.getEntity(id);
            return e == null || !e.isAlive();
        });
    }

    public static void clearServerCache() {
        SERVER_ACTIVATED_ENTITIES.clear();
        LAST_NON_EMPTY.clear();
        KNOWN_SERIALS.clear();
    }

    public static void clearClientCache() {
        CLIENT_PROXY.clearClientCache();
    }

    public static void handlePacket(int serialNumber, ClientSyncEffectPacket.Action action,
                                    @Nonnull List<Integer> entityIds) {
        CLIENT_PROXY.handlePacket(serialNumber, action, entityIds);
    }

    public static boolean shouldRenderEffect(int serialNumber, int entityId) {
        return CLIENT_PROXY.shouldRenderEffect(serialNumber, entityId);
    }

    public static void updateClientCache(int serialNumber, @Nonnull List<Integer> entityIds) {
        CLIENT_PROXY.handlePacket(serialNumber, ClientSyncEffectPacket.Action.FULL_SYNC, entityIds);
    }

    // 隔一层，服务端环境下不加载客户端专有的逻辑
    private interface IClientCacheProxy {
        void handlePacket(int serialNumber, ClientSyncEffectPacket.Action action, List<Integer> entityIds);

        boolean shouldRenderEffect(int serialNumber, int entityId);

        void clearClientCache();
    }

    private static class ClientCacheProxyImpl implements IClientCacheProxy {
        private final Map<Integer, Set<Integer>> cache = new ConcurrentHashMap<>();

        @Override
        public void handlePacket(int serialNumber, ClientSyncEffectPacket.Action action,
                                 List<Integer> entityIds) {
            switch (action) {
                case ADD -> cache.computeIfAbsent(serialNumber, k -> ConcurrentHashMap.newKeySet())
                        .addAll(entityIds);
                case REMOVE -> {
                    Set<Integer> set = cache.get(serialNumber);
                    if (set != null) entityIds.forEach(set::remove);
                }
                case FULL_SYNC -> {
                    Set<Integer> newSet = ConcurrentHashMap.newKeySet();
                    newSet.addAll(entityIds);
                    cache.put(serialNumber, newSet);
                }
            }
        }

        @Override
        public boolean shouldRenderEffect(int serialNumber, int entityId) {
            Set<Integer> set = cache.get(serialNumber);
            return set != null && set.contains(entityId);
        }

        @Override
        public void clearClientCache() {
            cache.clear();
        }
    }

    private static class ServerCacheProxyImpl implements IClientCacheProxy {
        @Override
        public void handlePacket(int sn, ClientSyncEffectPacket.Action a, List<Integer> ids) {
        }

        @Override
        public boolean shouldRenderEffect(int sn, int eid) {
            return false;
        }

        @Override
        public void clearClientCache() {
        }
    }
}
