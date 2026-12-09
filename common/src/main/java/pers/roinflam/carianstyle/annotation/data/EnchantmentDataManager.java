package pers.roinflam.carianstyle.annotation.data;

import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import pers.roinflam.carianstyle.utils.util.LogUtil;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.ServerTickEvent;

@EventBusSubscriber
public class EnchantmentDataManager {

    // 按服务端 tick 计，不用 currentTimeMillis()/50，卡顿时两者对不上
    private static long serverTickCount = 0;

    // 每个线程一份，不用加锁；80 = 附魔 id 约 30 字 + ':' + UUID 36 字，留点余量
    private static final ThreadLocal<StringBuilder> KEY_BUILDER =
            ThreadLocal.withInitial(() -> new StringBuilder(80));

    private static final Map<String, Long> COOLDOWNS = new ConcurrentHashMap<>();

    public static void setCooldown(@NotNull String enchantmentId, @NotNull UUID entityUuid, int durationTicks) {
        String key = buildKey(enchantmentId, entityUuid);
        long expireTime = serverTickCount + durationTicks;
        COOLDOWNS.put(key, expireTime);
    }

    public static boolean isOnCooldown(@NotNull String enchantmentId, @NotNull UUID entityUuid) {
        String key = buildKey(enchantmentId, entityUuid);
        Long expireTime = COOLDOWNS.get(key);

        if (expireTime == null) {
            return false;
        }

        if (serverTickCount >= expireTime) {
            COOLDOWNS.remove(key);
            return false;
        }

        return true;
    }

    public static int getRemainingCooldown(@NotNull String enchantmentId, @NotNull UUID entityUuid) {
        String key = buildKey(enchantmentId, entityUuid);
        Long expireTime = COOLDOWNS.get(key);

        if (expireTime == null) {
            return 0;
        }

        if (serverTickCount >= expireTime) {
            COOLDOWNS.remove(key);
            return 0;
        }

        return (int) (expireTime - serverTickCount);
    }

    public static void clearCooldown(@NotNull String enchantmentId, @NotNull UUID entityUuid) {
        String key = buildKey(enchantmentId, entityUuid);
        COOLDOWNS.remove(key);
    }

    public static void clearAllCooldowns(@NotNull UUID entityUuid) {
        String suffix = ":" + entityUuid;
        COOLDOWNS.entrySet().removeIf(entry -> entry.getKey().endsWith(suffix));
    }

    private static final Map<String, Integer> COUNTERS = new ConcurrentHashMap<>();

    private static final Map<String, Long> COUNTER_EXPIRY = new ConcurrentHashMap<>();

    public static int getCounter(@NotNull String counterId, @NotNull UUID entityUuid) {
        return getCounterByKey(buildKey(counterId, entityUuid));
    }

    private static int getCounterByKey(@NotNull String key) {
        Long expireTime = COUNTER_EXPIRY.get(key);
        if (expireTime != null && serverTickCount >= expireTime) {
            COUNTERS.remove(key);
            COUNTER_EXPIRY.remove(key);
            return 0;
        }

        return COUNTERS.getOrDefault(key, 0);
    }

    public static void setCounter(@NotNull String counterId, @NotNull UUID entityUuid, int value) {
        String key = buildKey(counterId, entityUuid);
        COUNTERS.put(key, value);
    }

    public static void setCounter(@NotNull String counterId, @NotNull UUID entityUuid, int value, int expiryTicks) {
        String key = buildKey(counterId, entityUuid);
        COUNTERS.put(key, value);
        COUNTER_EXPIRY.put(key, serverTickCount + expiryTicks);
    }

    public static int incrementCounter(@NotNull String counterId, @NotNull UUID entityUuid) {
        String key = buildKey(counterId, entityUuid);
        int newValue = getCounterByKey(key) + 1;
        COUNTERS.put(key, newValue);
        return newValue;
    }

    public static int incrementCounter(@NotNull String counterId, @NotNull UUID entityUuid, int expiryTicks) {
        String key = buildKey(counterId, entityUuid);
        int newValue = getCounterByKey(key) + 1;
        COUNTERS.put(key, newValue);
        COUNTER_EXPIRY.put(key, serverTickCount + expiryTicks);
        return newValue;
    }

    public static int decrementCounter(@NotNull String counterId, @NotNull UUID entityUuid) {
        String key = buildKey(counterId, entityUuid);
        int newValue = Math.max(0, getCounterByKey(key) - 1);
        COUNTERS.put(key, newValue);
        return newValue;
    }

    public static void resetCounter(@NotNull String counterId, @NotNull UUID entityUuid) {
        String key = buildKey(counterId, entityUuid);
        COUNTERS.remove(key);
        COUNTER_EXPIRY.remove(key);
    }

    public static void clearAllCounters(@NotNull UUID entityUuid) {
        String suffix = ":" + entityUuid;
        COUNTERS.entrySet().removeIf(entry -> entry.getKey().endsWith(suffix));
        COUNTER_EXPIRY.entrySet().removeIf(entry -> entry.getKey().endsWith(suffix));
    }

    private static final Map<String, Object> GENERIC_DATA = new ConcurrentHashMap<>();

    private static final Map<String, Long> GENERIC_DATA_EXPIRY = new ConcurrentHashMap<>();

    public static <T> void setData(@NotNull String dataId, @NotNull UUID entityUuid, @Nullable T data) {
        // 6000 刻 = 5 分钟；总得有个过期，不然没人取的数据一直留在表里
        setData(dataId, entityUuid, data, 6000);
    }

    public static <T> void setData(@NotNull String dataId, @NotNull UUID entityUuid, @Nullable T data, int expiryTicks) {
        String key = buildKey(dataId, entityUuid);
        if (data == null) {
            GENERIC_DATA.remove(key);
            GENERIC_DATA_EXPIRY.remove(key);
        } else {
            GENERIC_DATA.put(key, data);
            GENERIC_DATA_EXPIRY.put(key, serverTickCount + expiryTicks);
        }
    }

    @SuppressWarnings("unchecked")
    @Nullable
    public static <T> T getData(@NotNull String dataId, @NotNull UUID entityUuid) {
        String key = buildKey(dataId, entityUuid);

        Long expireTime = GENERIC_DATA_EXPIRY.get(key);
        if (expireTime != null && serverTickCount >= expireTime) {
            GENERIC_DATA.remove(key);
            GENERIC_DATA_EXPIRY.remove(key);
            return null;
        }

        return (T) GENERIC_DATA.get(key);
    }

    public static boolean hasData(@NotNull String dataId, @NotNull UUID entityUuid) {
        return getData(dataId, entityUuid) != null;
    }

    public static void refreshDataExpiry(@NotNull String dataId, @NotNull UUID entityUuid, int expiryTicks) {
        String key = buildKey(dataId, entityUuid);
        if (GENERIC_DATA.containsKey(key)) {
            GENERIC_DATA_EXPIRY.put(key, serverTickCount + expiryTicks);
        }
    }

    public static void removeData(@NotNull String dataId, @NotNull UUID entityUuid) {
        String key = buildKey(dataId, entityUuid);
        GENERIC_DATA.remove(key);
        GENERIC_DATA_EXPIRY.remove(key);
    }

    public static void clearAllData(@NotNull UUID entityUuid) {
        String suffix = ":" + entityUuid;
        GENERIC_DATA.entrySet().removeIf(entry -> entry.getKey().endsWith(suffix));
        GENERIC_DATA_EXPIRY.entrySet().removeIf(entry -> entry.getKey().endsWith(suffix));
    }

    private static String buildKey(@NotNull String id, @NotNull UUID uuid) {
        StringBuilder sb = KEY_BUILDER.get();
        sb.setLength(0);
        sb.append(id).append(':').append(uuidString(uuid));
        return sb.toString();
    }

    // UUID.toString() 每次都新建 36 字的串，每个玩家每 tick 都要拼键，所以按 UUID 缓存。
    // 怪物也会查冷却，超过 UUID_STRING_CACHE_LIMIT 条就整张清掉，内存有上限。
    private static String uuidString(@NotNull UUID uuid) {
        String s = UUID_STRINGS.get(uuid);
        if (s == null) {
            if (UUID_STRINGS.size() >= UUID_STRING_CACHE_LIMIT) {
                UUID_STRINGS.clear();
            }
            s = uuid.toString();
            UUID_STRINGS.put(uuid, s);
        }
        return s;
    }

    private static final int UUID_STRING_CACHE_LIMIT = 4096;
    private static final Map<UUID, String> UUID_STRINGS = new ConcurrentHashMap<>();

    private static long getCurrentGameTime() {
        return serverTickCount;
    }

    @SubscribeEvent
    public static void onServerTick(@NotNull ServerTickEvent.Post event) {

        serverTickCount++;

        // 过期的在取的时候就清掉了，这里只兜底清长期没人取的，30 秒一次够了
        if (serverTickCount % 600 == 0) {
            cleanupExpiredData();
        }
    }

    private static void cleanupExpiredData() {
        long currentTime = serverTickCount;
        int removedCount = 0;

        Iterator<Map.Entry<String, Long>> cooldownIterator = COOLDOWNS.entrySet().iterator();
        while (cooldownIterator.hasNext()) {
            if (cooldownIterator.next().getValue() <= currentTime) {
                cooldownIterator.remove();
                removedCount++;
            }
        }

        Iterator<Map.Entry<String, Long>> counterExpiryIterator = COUNTER_EXPIRY.entrySet().iterator();
        while (counterExpiryIterator.hasNext()) {
            Map.Entry<String, Long> entry = counterExpiryIterator.next();
            if (entry.getValue() <= currentTime) {
                COUNTERS.remove(entry.getKey());
                counterExpiryIterator.remove();
                removedCount++;
            }
        }

        Iterator<Map.Entry<String, Long>> dataExpiryIterator = GENERIC_DATA_EXPIRY.entrySet().iterator();
        while (dataExpiryIterator.hasNext()) {
            Map.Entry<String, Long> entry = dataExpiryIterator.next();
            if (entry.getValue() <= currentTime) {
                GENERIC_DATA.remove(entry.getKey());
                dataExpiryIterator.remove();
                removedCount++;
            }
        }

        if (removedCount > 0) {
            LogUtil.debug("清理过期数据: %d 条", removedCount);
        }
    }

    public static void clearAll() {
        COOLDOWNS.clear();
        COUNTERS.clear();
        COUNTER_EXPIRY.clear();
        GENERIC_DATA.clear();
        GENERIC_DATA_EXPIRY.clear();
        serverTickCount = 0;
        LogUtil.info("已清空所有附魔数据");
    }

    public static void clearAllForEntity(@NotNull UUID entityUuid) {
        clearAllCooldowns(entityUuid);
        clearAllCounters(entityUuid);
        clearAllData(entityUuid);
    }

    public static String getStatistics() {
        return String.format("附魔数据统计 - 冷却: %d, 计数器: %d, 通用数据: %d, 服务器Tick: %d",
                COOLDOWNS.size(), COUNTERS.size(), GENERIC_DATA.size(), serverTickCount);
    }
}
