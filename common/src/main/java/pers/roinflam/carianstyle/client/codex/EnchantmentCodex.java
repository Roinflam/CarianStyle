package pers.roinflam.carianstyle.client.codex;

import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.core.registries.BuiltInRegistries;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.codex.CodexTheme;
import pers.roinflam.carianstyle.codex.EnchantmentMeta;
import pers.roinflam.carianstyle.init.CarianStyleEnchantments;
import pers.roinflam.carianstyle.utils.util.LogUtil;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// 惰性构建，不在通用设置里建：搜索索引要用语言表里的真实文本，语言表在客户端资源重载后才就绪；切语言、重载资源后调 invalidate()。
// 只在客户端渲染线程访问，构建用 synchronized 防重复，建完的集合只读。
public final class EnchantmentCodex {

    private static final Object BUILD_LOCK = new Object();

    private static Map<String, EnchantmentMeta> byId = Collections.emptyMap();

    private static List<EnchantmentMeta> ordered = Collections.emptyList();

    private static volatile boolean built = false;

    private EnchantmentCodex() {
    }

    @Nonnull
    public static List<EnchantmentMeta> getAll() {
        ensureBuilt();
        return ordered;
    }

    @Nullable
    public static EnchantmentMeta get(@Nullable String id) {
        if (id == null) {
            return null;
        }
        ensureBuilt();
        return byId.get(id);
    }

    @Nonnull
    public static List<EnchantmentMeta> search(@Nullable String keyword,
                                               @Nullable CodexTheme theme) {
        ensureBuilt();
        String lower = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);

        List<EnchantmentMeta> result = new ArrayList<>(ordered.size());
        for (EnchantmentMeta meta : ordered) {
            if (theme != null && meta.getTheme() != theme) {
                continue;
            }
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

        Map<String, EnchantmentMeta> idMap = new HashMap<>();
        Map<Class<?>, EnchantmentMeta> classMap = new HashMap<>();
        List<EnchantmentMeta> list = new ArrayList<>();

        for (Enchantment enchantment : CarianStyleEnchantments.ENCHANTMENTS) {
            AutoRegisterEnchantment annotation =
                    enchantment.getClass().getAnnotation(AutoRegisterEnchantment.class);
            if (annotation == null) {
                // 走传统构造函数注册的附魔没有注解，无法进百科（也无法确定 id）
                continue;
            }

            EnchantmentMeta meta = new EnchantmentMeta(enchantment, annotation, resolveGroup(enchantment));
            meta.buildSearchIndex();

            idMap.put(meta.getId(), meta);
            classMap.put(enchantment.getClass(), meta);
            list.add(meta);
        }

        // 冲突关系直接调 isCompatibleWith 实测，不读注解：注解漏了同类别互斥和各附魔自己覆写的 checkCompatibility。
        // 实测和附魔台、铁砧的判定一致，规则以后怎么改都自动跟上；只在第一次打开界面时跑一次，约 1.7 万次调用。
        for (EnchantmentMeta meta : list) {
            Enchantment self = meta.getEnchantment();

            for (EnchantmentMeta other : list) {
                if (other == meta) {
                    continue;
                }
                if (!self.isCompatibleWith(other.getEnchantment())) {
                    meta.addConflict(other.getId());
                }
            }

            for (Enchantment foreign : BuiltInRegistries.ENCHANTMENT) {
                if (foreign == self || classMap.containsKey(foreign.getClass())) {
                    continue;
                }
                if (!self.isCompatibleWith(foreign)) {
                    meta.addForeignConflict(foreign);
                }
            }
        }

        Map<EnchantmentMeta.CodexGroup, List<EnchantmentMeta>> byGroup = new HashMap<>();
        for (EnchantmentMeta meta : list) {
            byGroup.computeIfAbsent(meta.getGroup(), k -> new ArrayList<>()).add(meta);
        }
        for (Map.Entry<EnchantmentMeta.CodexGroup, List<EnchantmentMeta>> entry : byGroup.entrySet()) {
            List<EnchantmentMeta> members = entry.getValue();
            if (members.size() < 2) {
                continue;
            }
            for (EnchantmentMeta meta : members) {
                boolean all = true;
                for (EnchantmentMeta other : members) {
                    if (other != meta && !meta.getConflictIds().contains(other.getId())) {
                        all = false;
                        break;
                    }
                }
                meta.markGroupConflict(all, members.size());
            }
        }

        // 组内稀有度从低到高：翻百科多半是找现在能拿到什么，同一主题里稀有度也大致是强度梯度
        list.sort((a, b) -> {
            int themeCmp = Integer.compare(a.getTheme().ordinal(), b.getTheme().ordinal());
            if (themeCmp != 0) {
                return themeCmp;
            }
            int rarityCmp = Integer.compare(rarityOrder(a), rarityOrder(b));
            if (rarityCmp != 0) {
                return rarityCmp;
            }
            return a.getDisplayName().getString().compareTo(b.getDisplayName().getString());
        });

        byId = Collections.unmodifiableMap(idMap);
        ordered = Collections.unmodifiableList(list);

        LogUtil.info("卡利亚式附魔 - 百科索引构建完成，收录 %d 个附魔，耗时 %d 毫秒",
                list.size(), System.currentTimeMillis() - start);
    }

    // 不用 EnchantmentRarity 的 ordinal()：声明顺序是给注册用的，有人调了枚举顺序，界面排序会悄悄跟着变
    private static int rarityOrder(@Nonnull EnchantmentMeta meta) {
        switch (meta.getRarity()) {
            case UNCOMMON:
                return 0;
            case RARE:
                return 1;
            case VERY_RARE:
            default:
                return 2;
        }
    }

    @Nonnull
    private static EnchantmentMeta.CodexGroup resolveGroup(@Nonnull Enchantment enchantment) {
        if (CarianStyleEnchantments.RECOLLECT.contains(enchantment)) {
            return EnchantmentMeta.CodexGroup.RECOLLECT;
        }
        if (CarianStyleEnchantments.COMBAT_SKILL.contains(enchantment)) {
            return EnchantmentMeta.CodexGroup.COMBAT_SKILL;
        }
        if (CarianStyleEnchantments.LAW.contains(enchantment)) {
            return EnchantmentMeta.CodexGroup.LAW;
        }
        if (CarianStyleEnchantments.DEAD.contains(enchantment)) {
            return EnchantmentMeta.CodexGroup.DEAD;
        }
        return EnchantmentMeta.CodexGroup.NORMAL;
    }
}
