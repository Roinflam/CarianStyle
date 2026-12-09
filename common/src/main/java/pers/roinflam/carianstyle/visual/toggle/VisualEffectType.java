package pers.roinflam.carianstyle.visual.toggle;

import net.minecraft.network.chat.Component;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Locale;

// 不做成一个总开关：出血、冻伤的视觉是看敌人状态的依据，战技范围圈是看打不打得到的依据，一刀切关掉 PVP 就成了盲打；informational 的在界面上标出来，让人知道关掉的代价。
// 渲染器在 @SubscribeEvent 开头判开关，要在 SharedEntityQuery 之前，放进循环里只省得了绘制
public enum VisualEffectType {

    HEMORRHAGE("hemorrhage", Category.STATUS, true),
    SCARLET_ROT("scarlet_rot", Category.STATUS, true),
    FROSTBITE("frostbite", Category.STATUS, true),
    INCISION("incision", Category.STATUS, true),
    SLEEP("sleep", Category.STATUS, true),
    BAD_OMEN("bad_omen", Category.STATUS, true),
    GRAVITAS("gravitas", Category.STATUS, true),
    GOLDEN_TREE("golden_tree", Category.STATUS, true),

    COMBAT_ART_BURST("combat_art_burst", Category.COMBAT_ART, true),
    COMBAT_ART_EFFECT("combat_art_effect", Category.COMBAT_ART, true),
    COMBAT_ART_EXTRA("combat_art_extra", Category.COMBAT_ART, false),
    HARD_ARROW_RANGE("hard_arrow_range", Category.COMBAT_ART, true),
    WATERFOWL_FLURRY("waterfowl_flurry", Category.COMBAT_ART, false),
    CARIAN_RETALIATION("carian_retaliation", Category.COMBAT_ART, true),
    SHIELD_WARD("shield_ward", Category.COMBAT_ART, true),

    AOE("aoe", Category.AREA, true),
    AURA_GROUND("aura_ground", Category.AREA, true),
    GLINTBLADES("glintblades", Category.AREA, false),

    CALAMITY("calamity", Category.SPECTACLE, false),
    DARK_MOON("dark_moon", Category.SPECTACLE, false),
    DAEDICAR_WOE("daedicar_woe", Category.SPECTACLE, false),
    HOWL_SHABRIRI("howl_shabriri", Category.SPECTACLE, false),
    TIME_REVERSAL("time_reversal", Category.SPECTACLE, false),

    STACK_HUD("stack_hud", Category.HUD, true),
    CODEX_INTRO("codex_intro", Category.HUD, false);

    // 写进了配置文件和语言键，改名的话玩家原来的开关就对不上了
    private final String key;

    private final Category category;

    private final boolean informational;

    private final String nameKey;

    private final String descKey;

    VisualEffectType(String key, Category category, boolean informational) {
        this.key = key;
        this.category = category;
        this.informational = informational;
        this.nameKey = "carianstyle.visual." + key;
        this.descKey = this.nameKey + ".desc";
    }

    @Nonnull
    public String getKey() {
        return key;
    }

    @Nonnull
    public Category getCategory() {
        return category;
    }

    public boolean isInformational() {
        return informational;
    }

    @Nonnull
    public Component getDisplayName() {
        return Component.translatable(nameKey);
    }

    @Nonnull
    public Component getDescription() {
        return Component.translatable(descKey);
    }

    @Nullable
    public static VisualEffectType byKey(@Nullable String key) {
        if (key == null) {
            return null;
        }
        String lower = key.toLowerCase(Locale.ROOT);
        for (VisualEffectType type : values()) {
            if (type.key.equals(lower)) {
                return type;
            }
        }
        return null;
    }

    public enum Category {
        STATUS("carianstyle.visual.category.status"),
        COMBAT_ART("carianstyle.visual.category.combat_art"),
        AREA("carianstyle.visual.category.area"),
        SPECTACLE("carianstyle.visual.category.spectacle"),
        HUD("carianstyle.visual.category.hud");

        private final String langKey;

        Category(String langKey) {
            this.langKey = langKey;
        }

        @Nonnull
        public Component getDisplayName() {
            return Component.translatable(langKey);
        }
    }
}
