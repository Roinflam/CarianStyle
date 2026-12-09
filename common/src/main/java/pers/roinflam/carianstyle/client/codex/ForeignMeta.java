package pers.roinflam.carianstyle.client.codex;

import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import pers.roinflam.carianstyle.codex.CodexEntry;
import pers.roinflam.carianstyle.codex.ItemProbe;
import pers.roinflam.carianstyle.platform.Services;

// 原版附魔本体没有描述；按通行的 <名称键>.desc / .description 两个后缀都查，装了补描述的模组这里自动就有。
// 都没有且是原版附魔时，退回本模组自带的 carianstyle.vanilla_desc.<路径>，优先级垫底，界面上标明是补充的。
// 补充描述不写成 enchantment.minecraft.*.desc：那是全局约定的键，按同一约定读取的模组会把它显示在提示框里，盖掉人家写的。
public final class ForeignMeta implements CodexEntry {

    private final Enchantment enchantment;

    private final ResourceLocation registryName;

    private final String key;

    private final String namespace;

    private final List<Item> applicableItems;

    private final List<String> foreignConflicts = new ArrayList<>();

    private final List<String> carianConflicts = new ArrayList<>();

    private final String[] descKeys;

    private String searchIndex = "";

    private static final Pattern FORMAT_ARG = Pattern.compile("%(?:(\\d+)\\$)?s");

    public ForeignMeta(@Nonnull Enchantment enchantment, @Nonnull ResourceLocation registryName) {
        this.enchantment = enchantment;
        this.registryName = registryName;
        this.key = registryName.toString();
        this.namespace = registryName.getNamespace();
        String base = enchantment.getDescriptionId();
        // 顺序即优先级：标准约定优先，本模组的补充永远排最后
        this.descKeys = "minecraft".equals(this.namespace)
                ? new String[]{base + ".desc", base + ".description",
                        "carianstyle.vanilla_desc." + registryName.getPath()}
                : new String[]{base + ".desc", base + ".description"};
        this.applicableItems = ItemProbe.probeByEnchantment(enchantment);
    }

    // 要在语言表就绪后调
    public void buildSearchIndex() {
        this.searchIndex = (getDisplayName().getString() + '\u0000' + key)
                .toLowerCase(Locale.ROOT);
    }

    public void addForeignConflict(@Nonnull String otherKey) {
        if (!otherKey.equals(key) && !foreignConflicts.contains(otherKey)) {
            foreignConflicts.add(otherKey);
        }
    }

    public void addCarianConflict(@Nonnull String carianId) {
        if (!carianConflicts.contains(carianId)) {
            carianConflicts.add(carianId);
        }
    }

    @Nonnull
    public Enchantment getEnchantment() {
        return enchantment;
    }

    @Nonnull
    public ResourceLocation getRegistryName() {
        return registryName;
    }

    @Nonnull
    public List<Item> getApplicableItems() {
        return applicableItems;
    }

    @Nonnull
    public List<String> getForeignConflicts() {
        return Collections.unmodifiableList(foreignConflicts);
    }

    @Nonnull
    public List<String> getCarianConflicts() {
        return Collections.unmodifiableList(carianConflicts);
    }

    @Nonnull
    public Component getDescription() {
        return getDescription(getMaxLevel());
    }

    // 有的模组描述里留了 %1$s 给等级，自己在提示框里填；不传参的话格式化失败会把占位符原样吐出来，所以把等级重复填进去。
    // 可变量几乎只有等级；万一填的是别的，数字不对，也比满屏 %1$s 强。
    @Nonnull
    public Component getDescription(int level) {
        String key = resolveDescKey();
        if (key == null) {
            return Component.translatable("carianstyle.codex.foreign.no_description");
        }
        int argCount = countFormatArgs(I18n.get(key));
        if (argCount <= 0) {
            return Component.translatable(key);
        }
        Object[] args = new Object[argCount];
        java.util.Arrays.fill(args, level);
        return Component.translatable(key, args);
    }

    private static int countFormatArgs(@Nonnull String text) {
        Matcher m = FORMAT_ARG.matcher(text);
        int highest = 0;
        int bare = 0;
        while (m.find()) {
            if (m.group(1) == null) {
                bare++;
            } else {
                // 带位置的占位符可以重复引用同一个参数，取最大序号才是真实的参数个数
                highest = Math.max(highest, Integer.parseInt(m.group(1)));
            }
        }
        return Math.max(highest, bare);
    }

    public boolean hasFormatArgs() {
        String key = resolveDescKey();
        return key != null && countFormatArgs(I18n.get(key)) > 0;
    }

    @Nullable
    private String resolveDescKey() {
        for (String key : descKeys) {
            if (I18n.exists(key)) {
                return key;
            }
        }
        return null;
    }

    @Nonnull
    public String getPreferredDescKey() {
        return descKeys[0];
    }

    public boolean isDescriptionSupplied() {
        String key = resolveDescKey();
        return key != null && key.startsWith("carianstyle.vanilla_desc.");
    }

    public boolean hasDescription() {
        return resolveDescKey() != null;
    }

    public int getMinLevel() {
        return enchantment.getMinLevel();
    }

    public int getWeight() {
        return enchantment.getRarity().getWeight();
    }

    @Override
    @Nonnull
    public String getKey() {
        return key;
    }

    @Override
    @Nonnull
    public Component getDisplayName() {
        return Component.translatable(enchantment.getDescriptionId());
    }

    @Override
    public int getMaxLevel() {
        return enchantment.getMaxLevel();
    }

    @Override
    @Nonnull
    public Component getRarityName() {
        return Component.translatable("carianstyle.codex.vanilla_rarity."
                + enchantment.getRarity().name().toLowerCase(Locale.ROOT));
    }

    @Override
    public int getRarityColor() {
        switch (enchantment.getRarity()) {
            case VERY_RARE:
                return 0xFFE0A05A;
            case RARE:
                return 0xFFC0A4E0;
            case UNCOMMON:
                return 0xFF9FD0C8;
            case COMMON:
            default:
                return 0xFF9C927E;
        }
    }

    @Override
    public int getRarityOrder() {
        // 原版稀有度枚举的声明顺序恰好是由常见到稀有，但仍显式写死语义，
        // 免得将来枚举顺序变了界面排序跟着悄悄变
        switch (enchantment.getRarity()) {
            case COMMON:
                return 0;
            case UNCOMMON:
                return 1;
            case RARE:
                return 2;
            case VERY_RARE:
            default:
                return 3;
        }
    }

    @Override
    public int getConflictCount() {
        return foreignConflicts.size() + carianConflicts.size();
    }

    @Override
    @Nonnull
    public String getGroupKey() {
        return namespace;
    }

    @Override
    @Nonnull
    public Component getGroupName() {
        if ("minecraft".equals(namespace)) {
            return Component.translatable("carianstyle.codex.foreign.vanilla");
        }
        return Component.literal(Services.client().modDisplayName(namespace).orElse(namespace));
    }

    @Override
    public int getGroupColor() {
        if ("minecraft".equals(namespace)) {
            return 0xFFB0B6C8;
        }
        // 按命名空间散列出一个稳定的色相：同一个模组每次进来颜色一致，
        // 不同模组彼此区分。限制在中高亮度，保证在暗底上看得清
        int hash = namespace.hashCode();
        float hue = Math.floorMod(hash, 360) / 360f;
        return 0xFF000000 | hsvToRgb(hue, 0.35f, 0.85f);
    }

    @Override
    public boolean matches(@Nullable String lowerKeyword) {
        return lowerKeyword == null || lowerKeyword.isEmpty() || searchIndex.contains(lowerKeyword);
    }

    private static int hsvToRgb(float h, float s, float v) {
        int i = (int) (h * 6);
        float f = h * 6 - i;
        float p = v * (1 - s);
        float q = v * (1 - f * s);
        float t = v * (1 - (1 - f) * s);
        float r;
        float g;
        float b;
        switch (i % 6) {
            case 0: r = v; g = t; b = p; break;
            case 1: r = q; g = v; b = p; break;
            case 2: r = p; g = v; b = t; break;
            case 3: r = p; g = q; b = v; break;
            case 4: r = t; g = p; b = v; break;
            default: r = v; g = p; b = q; break;
        }
        return ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
    }

    public boolean canEnchant(@Nonnull Item item) {
        return enchantment.canEnchant(new ItemStack(item));
    }
}
