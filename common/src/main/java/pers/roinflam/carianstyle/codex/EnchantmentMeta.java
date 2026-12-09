package pers.roinflam.carianstyle.codex;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.enchantment.Enchantment;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.utils.Reference;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

// 字段都在构造时算好：render 是每帧调的热路径，搜索时也要对全部附魔逐个匹配，不能在界面里读注解、拼字符串。
// 适用物品是 ItemProbe 拿原版物品实测出来的，不按分类名硬猜，自定义分类（SHIELD / ARMS / PICKAXE）也对得上。
public final class EnchantmentMeta implements CodexEntry {

    private final String id;

    private final Enchantment enchantment;

    private final Class<?> ownerClass;

    private final CodexGroup group;

    private final CodexTheme theme;

    private final EnchantmentRarity rarity;

    private final int maxLevel;

    private final List<EquipmentSlot> slots;

    private final List<Item> applicableItems;

    // customType 非空时用它，否则用原版 type() 的枚举名，和 EnchantmentRegistry.registerSingle 的解析顺序一致
    private final String categoryKey;

    // 实测 isCompatibleWith 得出，不只是注解里声明的那些
    private final List<String> conflictIds = new ArrayList<>();

    private final List<Enchantment> foreignConflicts = new ArrayList<>();

    // EnchantmentBase.checkCompatibility 里同类别互斥（GENERAL 除外），战技、追忆之间两两互斥；
    // 逐个列出来冲突栏会排满徽章，界面折成一句「与全部战技互斥」。
    private boolean conflictsWholeGroup;

    private int groupMemberCount;

    private final boolean treasure;

    private final boolean curse;

    private final String nameKey;

    private final String descKey;

    private String searchIndex = "";

    public EnchantmentMeta(@Nonnull Enchantment enchantment,
                    @Nonnull AutoRegisterEnchantment annotation,
                    @Nonnull CodexGroup group) {
        this.enchantment = enchantment;
        this.ownerClass = enchantment.getClass();
        this.id = annotation.id();
        this.group = group;
        // 未登记主题的归到最宽泛的「战技」，不至于从列表里消失
        CodexTheme resolved = CodexTheme.resolve(this.id);
        this.theme = resolved != null ? resolved : CodexTheme.ASH_OF_WAR;
        this.rarity = annotation.rarity();
        this.maxLevel = enchantment.getMaxLevel();
        this.treasure = annotation.forceTreasure() || enchantment.isTreasureOnly();
        this.curse = annotation.isCurse();

        this.nameKey = "enchantment." + Reference.MOD_ID + "." + this.id;
        this.descKey = this.nameKey + ".desc";

        List<EquipmentSlot> slotList = new ArrayList<>(annotation.slots().length);
        for (EnchantSlot slot : annotation.slots()) {
            slotList.add(slot.vanilla());
        }
        this.slots = Collections.unmodifiableList(slotList);

        this.applicableItems = ItemProbe.probe(annotation);

        String custom = annotation.customType();
        this.categoryKey = (custom != null && !custom.isEmpty())
                ? custom.toLowerCase(Locale.ROOT)
                : annotation.type().name().toLowerCase(Locale.ROOT);
    }

    // 语言表就绪前 translatable(...).getString() 返回的是原始键，要等首次打开界面时再建
    public void buildSearchIndex() {
        String name = Component.translatable(nameKey).getString();
        String desc = Component.translatable(descKey).getString();
        this.searchIndex = (name + '\u0000' + desc + '\u0000' + id).toLowerCase(Locale.ROOT);
    }

    public void addConflict(@Nonnull String otherId) {
        if (!otherId.equals(this.id) && !conflictIds.contains(otherId)) {
            conflictIds.add(otherId);
        }
    }

    public void addForeignConflict(@Nonnull Enchantment other) {
        if (!foreignConflicts.contains(other)) {
            foreignConflicts.add(other);
        }
    }

    public void markGroupConflict(boolean whole, int memberCount) {
        this.conflictsWholeGroup = whole;
        this.groupMemberCount = memberCount;
    }

    public boolean conflictsWithWholeGroup() {
        return conflictsWholeGroup;
    }

    public int getGroupMemberCount() {
        return groupMemberCount;
    }

    @Nonnull
    public List<Enchantment> getForeignConflicts() {
        return Collections.unmodifiableList(foreignConflicts);
    }

    @Override
    public boolean matches(@Nullable String lowerKeyword) {
        if (lowerKeyword == null || lowerKeyword.isEmpty()) {
            return true;
        }
        return searchIndex.contains(lowerKeyword);
    }

    @Nonnull
    public String getId() {
        return id;
    }

    @Override
    @Nonnull
    public String getKey() {
        return id;
    }

    @Override
    @Nonnull
    public Component getRarityName() {
        return Component.translatable("carianstyle.codex.rarity."
                + rarity.name().toLowerCase(Locale.ROOT));
    }

    @Override
    public int getRarityColor() {
        switch (rarity) {
            case VERY_RARE:
                return 0xFFE0A05A;
            case RARE:
                return 0xFFC0A4E0;
            case UNCOMMON:
            default:
                return 0xFF9C927E;
        }
    }

    @Override
    public int getRarityOrder() {
        switch (rarity) {
            case UNCOMMON:
                return 0;
            case RARE:
                return 1;
            case VERY_RARE:
            default:
                return 2;
        }
    }

    @Override
    public int getConflictCount() {
        return conflictIds.size() + foreignConflicts.size();
    }

    @Override
    @Nonnull
    public String getGroupKey() {
        return theme.getKey();
    }

    @Override
    @Nonnull
    public Component getGroupName() {
        return theme.getDisplayName();
    }

    @Override
    public int getGroupColor() {
        return theme.getAccentColor();
    }

    @Nonnull
    public Enchantment getEnchantment() {
        return enchantment;
    }

    @Nonnull
    public Class<?> getOwnerClass() {
        return ownerClass;
    }

    @Nonnull
    public CodexGroup getGroup() {
        return group;
    }

    @Nonnull
    public CodexTheme getTheme() {
        return theme;
    }

    @Nonnull
    public EnchantmentRarity getRarity() {
        return rarity;
    }

    @Override
    public int getMaxLevel() {
        return maxLevel;
    }

    @Nonnull
    public List<EquipmentSlot> getSlots() {
        return slots;
    }

    @Nonnull
    public List<Item> getApplicableItems() {
        return applicableItems;
    }

    @Nonnull
    public Component getCategoryName() {
        return Component.translatable("carianstyle.codex.category." + categoryKey);
    }

    @Nonnull
    public String getCategoryKey() {
        return categoryKey;
    }

    @Nonnull
    public List<String> getConflictIds() {
        return Collections.unmodifiableList(conflictIds);
    }

    public boolean isTreasure() {
        return treasure;
    }

    public boolean isCurse() {
        return curse;
    }

    @Nonnull
    @Override
    public Component getDisplayName() {
        return Component.translatable(nameKey);
    }

    @Nonnull
    public Component getDescription() {
        return Component.translatable(descKey);
    }

    public enum CodexGroup {
        NORMAL("carianstyle.codex.group.normal", 0xFF7FB2E5),
        COMBAT_SKILL("carianstyle.codex.group.combat_skill", 0xFFE5B35C),
        RECOLLECT("carianstyle.codex.group.recollect", 0xFFC08CE5),
        LAW("carianstyle.codex.group.law", 0xFF7FE5A8),
        DEAD("carianstyle.codex.group.dead", 0xFFE57F7F);

        private final String langKey;
        private final int accentColor;

        CodexGroup(String langKey, int accentColor) {
            this.langKey = langKey;
            this.accentColor = accentColor;
        }

        @Nonnull
        public Component getDisplayName() {
            return Component.translatable(langKey);
        }

        public int getAccentColor() {
            return accentColor;
        }
    }
}
