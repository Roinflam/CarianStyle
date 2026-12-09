package pers.roinflam.carianstyle.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import pers.roinflam.carianstyle.visual.toggle.VisualToggle;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

// 加主题：加一个枚举项和一套界面类，在 create 里接上。
// 标签页序号三套通用：0 附魔百科、1 特效开关、2 其他附魔；-1 / null 沿用该界面自己记住的。
public enum CodexTheme {
    CARIAN("carian"),
    CLASSIC("classic");

    public static final int TAB_CODEX = 0;
    public static final int TAB_EFFECTS = 1;
    public static final int TAB_OTHERS = 2;

    private final String id;

    CodexTheme(String id) {
        this.id = id;
    }

    @Nonnull
    public String id() {
        return id;
    }

    @Nonnull
    public String langKey() {
        return "carianstyle.codex.ui_theme." + id;
    }

    @Nonnull
    public Component title() {
        return Component.translatable(langKey());
    }

    @Nonnull
    public static CodexTheme byId(@Nullable String id) {
        if (id != null) {
            for (CodexTheme theme : values()) {
                if (theme.id.equals(id)) {
                    return theme;
                }
            }
        }
        return CARIAN;
    }

    @Nonnull
    public static CodexTheme current() {
        return byId(VisualToggle.codexTheme());
    }

    public static void select(@Nonnull CodexTheme theme) {
        VisualToggle.setCodexTheme(theme.id);
    }

    @Nonnull
    public Screen create(boolean skipIntro, int tab, @Nullable String enchantId, @Nullable String foreignKey) {
        switch (this) {
            case CLASSIC:
                pers.roinflam.carianstyle.client.gui.classic.CodexScreen.restore(tab, enchantId, foreignKey);
                return new pers.roinflam.carianstyle.client.gui.classic.CodexScreen(skipIntro);
            case CARIAN:
            default:
                CodexScreen.restore(tab, enchantId, foreignKey);
                return new CodexScreen(skipIntro);
        }
    }

    public void open(boolean skipIntro, int tab, @Nullable String enchantId, @Nullable String foreignKey) {
        Minecraft.getInstance().setScreen(create(skipIntro, tab, enchantId, foreignKey));
    }

    public static void openCurrent() {
        current().open(false, -1, null, null);
    }

    public static void switchTo(@Nonnull CodexTheme target, int tab,
                                @Nullable String enchantId, @Nullable String foreignKey) {
        if (target == current()) {
            return;
        }
        select(target);
        target.open(true, tab, enchantId, foreignKey);
    }
}
