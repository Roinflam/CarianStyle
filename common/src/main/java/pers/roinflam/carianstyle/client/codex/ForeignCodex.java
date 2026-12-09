package pers.roinflam.carianstyle.client.codex;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.core.registries.BuiltInRegistries;
import pers.roinflam.carianstyle.codex.EnchantmentMeta;
import pers.roinflam.carianstyle.init.CarianStyleEnchantments;
import pers.roinflam.carianstyle.utils.Reference;
import pers.roinflam.carianstyle.utils.util.LogUtil;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

// 冲突关系和 EnchantmentCodex 共用 isCompatibleWith 实测，不各自维护一份表，免得两边说法对不上。
// 外部附魔 N 个时两两互测是 N²，N=200 约 6.2 万次，只在客户端第一次打开界面时跑一次，几十毫秒。
public final class ForeignCodex {

    private static final Object BUILD_LOCK = new Object();

    private static Map<String, ForeignMeta> byKey = Collections.emptyMap();

    private static List<ForeignMeta> ordered = Collections.emptyList();

    private static volatile boolean built = false;

    private ForeignCodex() {
    }

    @Nonnull
    public static List<ForeignMeta> getAll() {
        ensureBuilt();
        return ordered;
    }

    @Nullable
    public static ForeignMeta get(@Nullable String key) {
        if (key == null) {
            return null;
        }
        ensureBuilt();
        return byKey.get(key);
    }

    @Nonnull
    public static List<ForeignMeta> search(@Nullable String keyword) {
        ensureBuilt();
        String lower = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<ForeignMeta> result = new ArrayList<>(ordered.size());
        for (ForeignMeta meta : ordered) {
            if (meta.matches(lower)) {
                result.add(meta);
            }
        }
        return result;
    }

    public static void invalidate() {
        synchronized (BUILD_LOCK) {
            built = false;
        }
    }

    private static void ensureBuilt() {
        if (built) {
            return;
        }
        synchronized (BUILD_LOCK) {
            if (built) {
                return;
            }
            build();
            built = true;
        }
    }

    private static void build() {
        long start = System.currentTimeMillis();

        Set<Enchantment> ours = new HashSet<>(CarianStyleEnchantments.ENCHANTMENTS);

        Map<String, ForeignMeta> keyMap = new HashMap<>();
        List<ForeignMeta> list = new ArrayList<>();

        for (Map.Entry<ResourceKey<Enchantment>, Enchantment> entry
                : BuiltInRegistries.ENCHANTMENT.entrySet()) {

            Enchantment enchantment = entry.getValue();
            ResourceLocation id = entry.getKey().location();

            // 实例和命名空间都判：本模组的附魔万一注册在别的命名空间下也排得掉
            if (ours.contains(enchantment) || Reference.MOD_ID.equals(id.getNamespace())) {
                continue;
            }

            ForeignMeta meta = new ForeignMeta(enchantment, id);
            meta.buildSearchIndex();
            keyMap.put(meta.getKey(), meta);
            list.add(meta);
        }

        buildConflicts(list);

        list.sort((a, b) -> {
            int groupCmp = compareNamespace(a.getGroupKey(), b.getGroupKey());
            if (groupCmp != 0) {
                return groupCmp;
            }
            int rarityCmp = Integer.compare(a.getRarityOrder(), b.getRarityOrder());
            if (rarityCmp != 0) {
                return rarityCmp;
            }
            return a.getDisplayName().getString().compareTo(b.getDisplayName().getString());
        });

        byKey = Collections.unmodifiableMap(keyMap);
        ordered = Collections.unmodifiableList(list);

        LogUtil.info("卡利亚式附魔 - 外部附魔索引构建完成，收录 %d 个，耗时 %d 毫秒",
                list.size(), System.currentTimeMillis() - start);
    }

    private static void buildConflicts(@Nonnull List<ForeignMeta> list) {
        for (ForeignMeta meta : list) {
            Enchantment self = meta.getEnchantment();
            for (ForeignMeta other : list) {
                if (other == meta) {
                    continue;
                }
                if (!self.isCompatibleWith(other.getEnchantment())) {
                    meta.addForeignConflict(other.getKey());
                }
            }
        }

        // 这里记「外部 → 本模组」，EnchantmentCodex 那边记的是反方向，两个标签页才能互相跳转
        for (EnchantmentMeta ours : EnchantmentCodex.getAll()) {
            Enchantment enchantment = ours.getEnchantment();
            for (ForeignMeta meta : list) {
                if (!enchantment.isCompatibleWith(meta.getEnchantment())) {
                    meta.addCarianConflict(ours.getId());
                }
            }
        }
    }

    private static int compareNamespace(@Nonnull String a, @Nonnull String b) {
        boolean va = "minecraft".equals(a);
        boolean vb = "minecraft".equals(b);
        if (va != vb) {
            return va ? -1 : 1;
        }
        return a.compareTo(b);
    }
}
