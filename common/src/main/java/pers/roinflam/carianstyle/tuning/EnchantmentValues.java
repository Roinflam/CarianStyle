package pers.roinflam.carianstyle.tuning;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import pers.roinflam.carianstyle.platform.Services;
import pers.roinflam.carianstyle.utils.Reference;
import pers.roinflam.carianstyle.utils.util.LogUtil;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// 不用 ForgeConfigSpec：spec 在模组构造时就 build 了，附魔的数值声明在各附魔类的静态初始化里，追加不进去。
// 模组更新改了默认值时，文件里仍等于记下的旧默认值的项跟着换新默认值，否则调平衡只对新装的服生效；服主改过的照旧保留。
// 这里只改行为数值，语言文件 enchantment.carianstyle.xxx.desc 里的数是写死的，要另外同步。
// 各端读各自的文件；客户端也要读的值（渲染的范围圈、HUD 倒计时）用 defineShared，登录时下发成覆盖值、断线清掉，只在确实要客户端读时用。
public final class EnchantmentValues {

    private static final String FILE_NAME = "enchantment_values.json";

    private static final String COMMENT_KEY = "__README__";

    private static final String[] README = {
            "CarianStyle 附魔数值配置 / Enchantment value overrides.",
            "修改后重启服务器或在百科界面点击「重载数值」生效。",
            "!! 重要：本文件只改行为数值，不会改附魔的说明文字。",
            "!! 调整数值后请自行同步修改语言文件中的 enchantment.carianstyle.<id>.desc，",
            "!! 否则玩家看到的描述会与实际效果不符。",
            "每个数值的允许范围见 range 字段；超出范围的值会被自动收拢到边界并记录警告。",
            "value 与 default 相同的项视为没改过：模组更新调整默认值时会自动跟着换成新值。"
    };

    private static final Map<String, Handle> HANDLES = new ConcurrentHashMap<>();

    private static volatile boolean loaded = false;

    private EnchantmentValues() {
    }

    @Nonnull
    public static Handle define(@Nonnull String enchantmentId, @Nonnull String key,
                                double defaultValue, double min, double max) {
        return define(enchantmentId, key, defaultValue, min, max, false, false);
    }

    @Nonnull
    public static Handle defineShared(@Nonnull String enchantmentId, @Nonnull String key,
                                      double defaultValue, double min, double max) {
        return define(enchantmentId, key, defaultValue, min, max, false, true);
    }

    @Nonnull
    public static Handle defineShared(@Nonnull String enchantmentId, @Nonnull String key,
                                      int defaultValue, int min, int max) {
        return define(enchantmentId, key, defaultValue, min, max, true, true);
    }

    @Nonnull
    public static Handle define(@Nonnull String enchantmentId, @Nonnull String key,
                                int defaultValue, int min, int max) {
        return define(enchantmentId, key, defaultValue, min, max, true, false);
    }

    @Nonnull
    private static Handle define(@Nonnull String enchantmentId, @Nonnull String key,
                                 double defaultValue, double min, double max,
                                 boolean integral, boolean shared) {
        if (min > max) {
            throw new IllegalArgumentException(
                    "数值 " + enchantmentId + "." + key + " 的 min(" + min + ") 大于 max(" + max + ")");
        }
        if (defaultValue < min || defaultValue > max) {
            throw new IllegalArgumentException(
                    "数值 " + enchantmentId + "." + key + " 的默认值 " + defaultValue + " 超出 [" + min + ", " + max + "]");
        }

        String compound = enchantmentId + '.' + key;
        Handle existing = HANDLES.get(compound);
        if (existing != null) {
            LogUtil.warn("卡利亚式附魔 - 数值 %s 被重复声明，保留首次声明的默认值 %s",
                    compound, existing.defaultValue);
            return existing;
        }

        Handle handle = new Handle(enchantmentId, key, compound, defaultValue, min, max, integral, shared);
        HANDLES.put(compound, handle);
        return handle;
    }

    public static double getDouble(@Nonnull String enchantmentId, @Nonnull String key) {
        Handle handle = HANDLES.get(enchantmentId + '.' + key);
        if (handle == null) {
            LogUtil.warn("卡利亚式附魔 - 读取了未声明的数值 %s.%s，返回 0", enchantmentId, key);
            return 0.0D;
        }
        return handle.get();
    }

    public static int getInt(@Nonnull String enchantmentId, @Nonnull String key) {
        Handle handle = HANDLES.get(enchantmentId + '.' + key);
        if (handle == null) {
            LogUtil.warn("卡利亚式附魔 - 读取了未声明的数值 %s.%s，返回 0", enchantmentId, key);
            return 0;
        }
        return handle.getInt();
    }

    @Nonnull
    public static List<Handle> handlesOf(@Nonnull String enchantmentId) {
        List<Handle> result = new ArrayList<>();
        for (Handle handle : HANDLES.values()) {
            if (handle.enchantmentId.equals(enchantmentId)) {
                result.add(handle);
            }
        }
        result.sort(Comparator.comparing(h -> h.key));
        return result;
    }

    public static boolean isLoaded() {
        return loaded;
    }

    // 排序只为抓包和日志好读，协议不依赖顺序
    @Nonnull
    public static List<Handle> sharedHandles() {
        List<Handle> result = new ArrayList<>();
        for (Handle handle : HANDLES.values()) {
            if (handle.shared) {
                result.add(handle);
            }
        }
        result.sort(Comparator.comparing(h -> h.compoundKey));
        return result;
    }

    // 只认本端已声明且标了共享的键，版本不一致发来的未知键直接忽略。
    // 值收拢到本端声明的范围：范围是本端代码定的，不该由对端决定。
    public static int applySynced(@Nonnull Map<String, Double> values) {
        int applied = 0;
        for (Map.Entry<String, Double> entry : values.entrySet()) {
            Handle handle = HANDLES.get(entry.getKey());
            if (handle == null || !handle.shared) {
                LogUtil.debug("卡利亚式附魔 - 忽略服务端下发的未知共享数值：%s", entry.getKey());
                continue;
            }
            double value = Math.min(handle.max, Math.max(handle.min, entry.getValue()));
            handle.applySynced(value);
            applied++;
        }
        LogUtil.debug("卡利亚式附魔 - 已应用服务端下发的 %d 项共享数值", applied);
        return applied;
    }

    public static void clearSynced() {
        for (Handle handle : HANDLES.values()) {
            handle.clearSynced();
        }
    }

    // 第一次加载要排在附魔注册之后：注册时才跑各附魔类的静态初始化，声明没做完就加载，写回的文件会缺键
    public static boolean reload() {
        Path path = resolvePath();
        JsonObject existing = read(path);

        int overridden = 0;
        for (Handle handle : HANDLES.values()) {
            JsonElement element = findValue(existing, handle);
            if (element == null || !element.isJsonPrimitive()) {
                handle.current = handle.defaultValue;
                continue;
            }
            JsonPrimitive primitive = element.getAsJsonPrimitive();
            if (!primitive.isNumber()) {
                LogUtil.warn("卡利亚式附魔 - 数值 %s 不是数字，已回退默认值 %s",
                        handle.compoundKey, handle.defaultValue);
                handle.current = handle.defaultValue;
                continue;
            }

            double raw = primitive.getAsDouble();

            // 服主没改过（值 = 文件记下的旧默认值）、而代码里的默认值变了：跟随新默认值
            Double recordedDefault = findRecordedDefault(existing, handle);
            if (recordedDefault != null && sameValue(raw, recordedDefault)
                    && !sameValue(recordedDefault, handle.defaultValue)) {
                LogUtil.info("卡利亚式附魔 - 数值 %s 未被修改过，默认值已更新：%s → %s",
                        handle.compoundKey, raw, handle.defaultValue);
                handle.current = handle.defaultValue;
                continue;
            }

            double clamped = Math.min(handle.max, Math.max(handle.min, raw));
            if (clamped != raw) {
                LogUtil.warn("卡利亚式附魔 - 数值 %s 的值 %s 超出范围 [%s, %s]，已收拢为 %s",
                        handle.compoundKey, raw, handle.min, handle.max, clamped);
            }
            handle.current = clamped;
            if (clamped != handle.defaultValue) {
                overridden++;
            }
        }

        boolean ok = write(path);
        loaded = true;
        LogUtil.info("卡利亚式附魔 - 数值配置加载完成：共 %d 项，其中 %d 项被服主修改",
                HANDLES.size(), overridden);
        if (overridden > 0) {
            LogUtil.warn("卡利亚式附魔 - 检测到 %d 项数值被修改，请记得同步修改语言文件中的附魔描述", overridden);
        }
        return ok;
    }

    @Nonnull
    private static Path resolvePath() {
        Path dir = Services.platform().configDir().resolve(Reference.MOD_ID);
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            LogUtil.error("卡利亚式附魔 - 创建配置目录失败", e);
        }
        return dir.resolve(FILE_NAME);
    }

    @Nonnull
    private static JsonObject read(@Nonnull Path path) {
        if (!Files.isRegularFile(path)) {
            return new JsonObject();
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (root != null && root.isJsonObject()) {
                return root.getAsJsonObject();
            }
            LogUtil.warn("卡利亚式附魔 - %s 的根节点不是对象，将按默认值重建", FILE_NAME);
        } catch (Exception e) {
            LogUtil.error("卡利亚式附魔 - 读取 " + FILE_NAME + " 失败，将按默认值重建", e);
        }
        return new JsonObject();
    }

    @Nullable
    private static JsonElement findValue(@Nonnull JsonObject root, @Nonnull Handle handle) {
        JsonElement group = root.get(handle.enchantmentId);
        if (group == null || !group.isJsonObject()) {
            return null;
        }
        JsonElement entry = group.getAsJsonObject().get(handle.key);
        if (entry == null) {
            return null;
        }
        // 条目形态为 {"value": x, "range": "..."}；也兼容直接写数字的简写形态
        if (entry.isJsonObject()) {
            return entry.getAsJsonObject().get("value");
        }
        return entry;
    }

    @Nullable
    private static Double findRecordedDefault(@Nonnull JsonObject root, @Nonnull Handle handle) {
        JsonElement group = root.get(handle.enchantmentId);
        if (group == null || !group.isJsonObject()) {
            return null;
        }
        JsonElement entry = group.getAsJsonObject().get(handle.key);
        if (entry == null || !entry.isJsonObject()) {
            return null;
        }
        JsonElement recorded = entry.getAsJsonObject().get("default");
        if (recorded == null || !recorded.isJsonPrimitive() || !recorded.getAsJsonPrimitive().isNumber()) {
            return null;
        }
        return recorded.getAsDouble();
    }

    // 整数项写文件时是 int、默认值是 double，浮点项又经过一次 JSON 往返，不能直接用 ==
    private static boolean sameValue(double a, double b) {
        return Math.abs(a - b) <= 1.0E-9D * Math.max(1.0D, Math.max(Math.abs(a), Math.abs(b)));
    }

    private static boolean write(@Nonnull Path path) {
        JsonObject root = new JsonObject();

        JsonArray readme = new JsonArray();
        for (String line : README) {
            readme.add(line);
        }
        readme.add("Client-only HUD / visual settings: config/carianstyle/client_visual.json and visual_toggle.json; configure on each client, not here.");
        readme.add("客户端专属 HUD/特效设置见 config/carianstyle/client_visual.json 和 visual_toggle.json；由各玩家在客户端修改，不在本文件配置。");
        root.add(COMMENT_KEY, readme);

        List<Handle> all = new ArrayList<>(HANDLES.values());
        all.sort(Comparator.comparing((Handle h) -> h.enchantmentId).thenComparing(h -> h.key));

        for (Handle handle : all) {
            JsonObject group = root.has(handle.enchantmentId) && root.get(handle.enchantmentId).isJsonObject()
                    ? root.getAsJsonObject(handle.enchantmentId)
                    : new JsonObject();

            JsonObject entry = new JsonObject();
            if (handle.integral) {
                entry.addProperty("value", (int) Math.round(handle.current));
            } else {
                entry.addProperty("value", handle.current);
            }
            entry.addProperty("default", handle.integral
                    ? (double) Math.round(handle.defaultValue) : handle.defaultValue);
            entry.addProperty("range", handle.min + " ~ " + handle.max);

            group.add(handle.key, entry);
            root.add(handle.enchantmentId, group);
        }

        try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root, writer);
            return true;
        } catch (Exception e) {
            LogUtil.error("卡利亚式附魔 - 写入 " + FILE_NAME + " 失败", e);
            return false;
        }
    }

    // 附魔类把句柄存成 static final 字段直接调 get()，连一次 HashMap 查询都省了，tick 路径里也能用
    public static final class Handle {

        private final String enchantmentId;

        private final String key;

        private final String compoundKey;

        private final double defaultValue;

        private final double min;

        private final double max;

        private final boolean integral;

        private final boolean shared;

        private volatile double current;

        // null 表示没有覆盖。用 Double 不用 double 加一个布尔标志：分成两个字段会读到标志已置位、值还没写进去的中间状态
        private volatile Double syncedOverride;

        Handle(String enchantmentId, String key, String compoundKey,
               double defaultValue, double min, double max, boolean integral, boolean shared) {
            this.enchantmentId = enchantmentId;
            this.key = key;
            this.compoundKey = compoundKey;
            this.defaultValue = defaultValue;
            this.min = min;
            this.max = max;
            this.integral = integral;
            this.shared = shared;
            this.current = defaultValue;
        }

        public double get() {
            Double override = syncedOverride;
            return override != null ? override : current;
        }

        public boolean isShared() {
            return shared;
        }

        void applySynced(double value) {
            this.syncedOverride = value;
        }

        void clearSynced() {
            this.syncedOverride = null;
        }

        public boolean isSynced() {
            return syncedOverride != null;
        }

        public int getInt() {
            return (int) Math.round(current);
        }

        @Nonnull
        public String getKey() {
            return key;
        }

        @Nonnull
        public String getEnchantmentId() {
            return enchantmentId;
        }

        @Nonnull
        public String getCompoundKey() {
            return compoundKey;
        }

        public double getDefaultValue() {
            return defaultValue;
        }

        public double getMin() {
            return min;
        }

        public double getMax() {
            return max;
        }

        public boolean isIntegral() {
            return integral;
        }

        // 只看 current 不看 syncedOverride：问的是这台机器上的配置文件改没改过，正在用谁的值看 isSynced()
        public boolean isOverridden() {
            return current != defaultValue;
        }
    }
}
