package pers.roinflam.carianstyle.codex;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.enchantment.Enchantment;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public interface CodexEntry {

    // 本模组附魔用裸 id，外部附魔用「命名空间:路径」；界面靠键里有没有冒号判断跳哪个标签页
    @Nonnull
    String getKey();

    @Nonnull
    Component getDisplayName();

    int getMaxLevel();

    @Nonnull
    Component getRarityName();

    int getRarityColor();

    int getRarityOrder();

    int getConflictCount();

    @Nonnull
    String getGroupKey();

    @Nonnull
    Component getGroupName();

    int getGroupColor();

    boolean matches(@Nullable String lowerKeyword);

    @Nonnull
    Enchantment getEnchantment();

    @Nullable
    default Component getRowNote() {
        return null;
    }

    default int getRowNoteColor() {
        return 0xFF6A6255;
    }

    default boolean isRowDimmed() {
        return false;
    }
}
