package pers.roinflam.carianstyle.config;

import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import pers.roinflam.carianstyle.base.enchantment.LevelDecay;

import java.util.ArrayList;
import java.util.List;

public class ClothConfigScreen {

    public static Screen createConfigScreen(Screen parent) {
        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Component.translatable("config.carianstyle.title"))
                .setSavingRunnable(() -> {
                    ConfigLoader.COMMON_CONFIG.save();
                    ConfigLoader.bake();
                });

        ConfigEntryBuilder entryBuilder = builder.entryBuilder();

        ConfigCategory debugCategory = builder.getOrCreateCategory(
                Component.translatable("config.carianstyle.category.debug"));

        debugCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.enableDetailedLogging"),
                        ConfigLoader.COMMON.enableDetailedLogging.get())
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.carianstyle.enableDetailedLogging.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.enableDetailedLogging::set)
                .build());

        ConfigCategory enchantmentCategory = builder.getOrCreateCategory(
                Component.translatable("config.carianstyle.category.enchantment"));

        enchantmentCategory.addEntry(entryBuilder.startStrList(
                        Component.translatable("config.carianstyle.uninstallEnchantment"),
                        new ArrayList<>(ConfigLoader.COMMON.uninstallEnchantment.get()))
                .setDefaultValue(List.of())
                .setTooltip(Component.translatable("config.carianstyle.uninstallEnchantment.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.uninstallEnchantment::set)
                .build());

        enchantmentCategory.addEntry(entryBuilder.startIntField(
                        Component.translatable("config.carianstyle.rockBlasterMaxRange"),
                        ConfigLoader.COMMON.rockBlasterMaxRange.get())
                .setDefaultValue(10)
                .setMin(0)
                .setMax(20)
                .setTooltip(Component.translatable("config.carianstyle.rockBlasterMaxRange.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.rockBlasterMaxRange::set)
                .build());

        enchantmentCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.rockBlasterSuppressCommonDrops"),
                        ConfigLoader.COMMON.rockBlasterSuppressCommonDrops.get())
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.carianstyle.rockBlasterSuppressCommonDrops.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.rockBlasterSuppressCommonDrops::set)
                .build());

        enchantmentCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.rockBlasterDirectDigOnly"),
                        ConfigLoader.COMMON.rockBlasterDirectDigOnly.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.carianstyle.rockBlasterDirectDigOnly.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.rockBlasterDirectDigOnly::set)
                .build());

        enchantmentCategory.addEntry(entryBuilder.startIntField(
                        Component.translatable("config.carianstyle.prayerfulStrikeMaxHealth"),
                        ConfigLoader.COMMON.prayerfulStrikeMaxHealth.get())
                .setDefaultValue(1000)
                .setMin(0)
                .setMax(1000000)
                .setTooltip(Component.translatable("config.carianstyle.prayerfulStrikeMaxHealth.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.prayerfulStrikeMaxHealth::set)
                .build());

        ConfigCategory trueDamageCategory = builder.getOrCreateCategory(
                Component.translatable("config.carianstyle.category.trueDamage"));

        trueDamageCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.enableTrueDamage"),
                        ConfigLoader.COMMON.enableTrueDamage.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.carianstyle.enableTrueDamage.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.enableTrueDamage::set)
                .build());

        ConfigCategory treasureCategory = builder.getOrCreateCategory(
                Component.translatable("config.carianstyle.category.treasure"));

        treasureCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.isTreasureVeryRareEnchantment"),
                        ConfigLoader.COMMON.isTreasureVeryRareEnchantment.get())
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.carianstyle.isTreasureVeryRareEnchantment.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.isTreasureVeryRareEnchantment::set)
                .build());

        treasureCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.isTreasureRareEnchantment"),
                        ConfigLoader.COMMON.isTreasureRareEnchantment.get())
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.carianstyle.isTreasureRareEnchantment.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.isTreasureRareEnchantment::set)
                .build());

        treasureCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.isTreasureUncommonEnchantment"),
                        ConfigLoader.COMMON.isTreasureUncommonEnchantment.get())
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.carianstyle.isTreasureUncommonEnchantment.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.isTreasureUncommonEnchantment::set)
                .build());

        ConfigCategory balanceCategory = builder.getOrCreateCategory(
                Component.translatable("config.carianstyle.category.balance"));

        balanceCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.levelLimit"),
                        ConfigLoader.COMMON.levelLimit.get())
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.carianstyle.levelLimit.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.levelLimit::set)
                .build());

        balanceCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.levelDecay.enabled"),
                        ConfigLoader.COMMON.levelDecayEnabled.get())
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.carianstyle.levelDecay.enabled.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.levelDecayEnabled::set)
                .build());

        balanceCategory.addEntry(entryBuilder.startIntField(
                        Component.translatable("config.carianstyle.levelDecay.threshold"),
                        ConfigLoader.COMMON.levelDecayThreshold.get())
                .setDefaultValue(0)
                .setMin(0)
                .setMax(10000)
                .setTooltip(Component.translatable("config.carianstyle.levelDecay.threshold.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.levelDecayThreshold::set)
                .build());

        balanceCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.levelDecay.byMultiple"),
                        ConfigLoader.COMMON.levelDecayByMultiple.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.carianstyle.levelDecay.byMultiple.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.levelDecayByMultiple::set)
                .build());

        balanceCategory.addEntry(entryBuilder.startStrList(
                        Component.translatable("config.carianstyle.levelDecay.curve"),
                        new ArrayList<>(ConfigLoader.COMMON.levelDecayCurve.get()))
                .setDefaultValue(new ArrayList<>(LevelDecay.DEFAULT_CURVE))
                .setTooltip(Component.translatable("config.carianstyle.levelDecay.curve.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.levelDecayCurve::set)
                .build());

        balanceCategory.addEntry(entryBuilder.startIntField(
                        Component.translatable("config.carianstyle.levelDecay.maxLevel"),
                        ConfigLoader.COMMON.levelDecayMaxLevel.get())
                .setDefaultValue(0)
                .setMin(0)
                .setMax(100000)
                .setTooltip(Component.translatable("config.carianstyle.levelDecay.maxLevel.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.levelDecayMaxLevel::set)
                .build());

        balanceCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.levelDecay.showInName"),
                        ConfigLoader.COMMON.levelDecayShowInName.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.carianstyle.levelDecay.showInName.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.levelDecayShowInName::set)
                .build());

        balanceCategory.addEntry(entryBuilder.startDoubleField(
                        Component.translatable("config.carianstyle.enchantingDifficulty"),
                        ConfigLoader.COMMON.enchantingDifficulty.get())
                .setDefaultValue(1.0)
                .setMin(0.1)
                .setMax(10.0)
                .setTooltip(Component.translatable("config.carianstyle.enchantingDifficulty.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.enchantingDifficulty::set)
                .build());

        balanceCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.useVanillaRarityWeight"),
                        ConfigLoader.COMMON.useVanillaRarityWeight.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.carianstyle.useVanillaRarityWeight.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.useVanillaRarityWeight::set)
                .build());

        balanceCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.allowVillagerBookTrade"),
                        ConfigLoader.COMMON.allowVillagerBookTrade.get())
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.carianstyle.allowVillagerBookTrade.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.allowVillagerBookTrade::set)
                .build());

        ConfigCategory mobTriggerCategory = builder.getOrCreateCategory(
                Component.translatable("config.carianstyle.category.mobTrigger"));

        mobTriggerCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.allowMobTriggerEnchantments"),
                        ConfigLoader.COMMON.allowMobTriggerEnchantments.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.carianstyle.allowMobTriggerEnchantments.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.allowMobTriggerEnchantments::set)
                .build());

        mobTriggerCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.allowMobTriggerDeathEnchantments"),
                        ConfigLoader.COMMON.allowMobTriggerDeathEnchantments.get())
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.carianstyle.allowMobTriggerDeathEnchantments.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.allowMobTriggerDeathEnchantments::set)
                .build());

        ConfigCategory stealthCategory = builder.getOrCreateCategory(
                Component.translatable("config.carianstyle.category.stealth"));

        stealthCategory.addEntry(entryBuilder.startBooleanToggle(
                        Component.translatable("config.carianstyle.hideStealthHitbox"),
                        ConfigLoader.COMMON.hideStealthHitbox.get())
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.carianstyle.hideStealthHitbox.tooltip"))
                .setSaveConsumer(ConfigLoader.COMMON.hideStealthHitbox::set)
                .build());

        return builder.build();
    }
}
