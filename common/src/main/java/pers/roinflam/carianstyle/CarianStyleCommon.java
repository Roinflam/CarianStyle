package pers.roinflam.carianstyle;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.init.CarianStyleEnchantments;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.Reference;
import pers.roinflam.carianstyle.utils.util.LogUtil;
import pers.roinflam.carianstyle.visual.CarianStyleCombatStateDisplay;
import pers.roinflam.carianstyle.visual.CarianStyleConditionDisplay;
import pers.roinflam.carianstyle.visual.CarianStyleFireStyleDisplay;
import pers.roinflam.carianstyle.visual.CarianStyleStackDisplays;
import pers.roinflam.carianstyle.visual.CarianStyleTimeReversalDisplay;

import java.util.Arrays;

// 平台入口要在主线程上调：叠层显示的登记表是普通集合，不能并发写
public final class CarianStyleCommon {

    private static boolean done;

    private CarianStyleCommon() {
    }

    public static synchronized void setup() {
        if (done) {
            throw new IllegalStateException("通用设置已经做过了");
        }
        done = true;

        LogUtil.info("卡利亚式附魔 - 开始通用设置阶段");

        LogUtil.info("卡利亚式附魔 - 正在注册叠层显示");
        CarianStyleStackDisplays.init();
        LogUtil.debug("卡利亚式附魔 - 叠层显示注册完成");

        LogUtil.info("卡利亚式附魔 - 正在验证配置文件");
        loadAndValidateConfig();
        LogUtil.debug("卡利亚式附魔 - 配置文件验证完成");

        logRegisteredContent();

        performFinalValidation();

        LogUtil.info("卡利亚式附魔 - 通用设置阶段完成");

        CarianStyleCombatStateDisplay.register();
        CarianStyleConditionDisplay.register();
        CarianStyleFireStyleDisplay.register();
        CarianStyleTimeReversalDisplay.register();

        // 放在最后：附魔都注册完、数值项都声明了，写回的文件才不缺键
        EnchantmentValues.reload();
    }

    private static void loadAndValidateConfig() {
        LogUtil.debug("卡利亚式附魔 - 正在验证配置文件");

        if (ConfigLoader.uninstallEnchantment != null && ConfigLoader.uninstallEnchantment.length > 0) {
            LogUtil.warn("卡利亚式附魔 - 检测到 %d 个被禁用的附魔", ConfigLoader.uninstallEnchantment.length);
            LogUtil.debug("卡利亚式附魔 - 禁用的附魔列表：%s", Arrays.toString(ConfigLoader.uninstallEnchantment));

            // 对不上任何附魔的条目不会报错，只会悄悄不生效（例如填了显示名、拼错了 id），逐条点名
            for (String entry : ConfigLoader.uninstallEnchantment) {
                boolean known = false;
                for (ResourceLocation key : BuiltInRegistries.ENCHANTMENT.keySet()) {
                    if (Reference.MOD_ID.equals(key.getNamespace()) && ConfigLoader.entryNamesEnchantment(entry, key.getPath())) {
                        known = true;
                        break;
                    }
                }
                if (!known) {
                    LogUtil.warn("卡利亚式附魔 - uninstallEnchantment 中的「%s」没有对应的附魔，这一项不会生效（应填附魔 id，例如 prayerful_strike）", entry);
                }
            }
        }

        if (ConfigLoader.rockBlasterMaxRange > 15) {
            LogUtil.warn("卡利亚式附魔 - 碎岩者最大范围设置过大（%d），可能导致性能问题",
                    ConfigLoader.rockBlasterMaxRange);
        }
        LogUtil.debug("卡利亚式附魔 - 碎岩者最大范围：%d", ConfigLoader.rockBlasterMaxRange);

        LogUtil.debug("卡利亚式附魔 - 祈祷打击最大生命值：%d", ConfigLoader.prayerfulStrikeMaxHealth);

        if (ConfigLoader.enchantingDifficulty != 1.0) {
            LogUtil.info("卡利亚式附魔 - 附魔难度倍率已设置为：%.2f", ConfigLoader.enchantingDifficulty);
        }
        LogUtil.debug("卡利亚式附魔 - 附魔难度倍率：%.2f", ConfigLoader.enchantingDifficulty);

        if (ConfigLoader.isTreasureVeryRaryEnchantment) {
            LogUtil.info("卡利亚式附魔 - 超稀有(Very Rare)级别附魔已变为宝藏附魔");
        }
        if (ConfigLoader.isTreasureRaryEnchantment) {
            LogUtil.info("卡利亚式附魔 - 稀有(Rare)级别附魔已变为宝藏附魔");
        }
        if (ConfigLoader.isTreasureUncommonEnchantment) {
            LogUtil.info("卡利亚式附魔 - 罕见(Uncommon)级别附魔已变为宝藏附魔");
        }

        if (ConfigLoader.levelLimit) {
            LogUtil.info("卡利亚式附魔 - 附魔等级限制已启用");
        }
        LogUtil.debug("卡利亚式附魔 - 附魔等级限制：%s", ConfigLoader.levelLimit ? "启用" : "禁用");

        if (ConfigLoader.enableDetailedLogging) {
            LogUtil.info("卡利亚式附魔 - 详细日志已启用");
        }
        LogUtil.debug("卡利亚式附魔 - 详细日志状态：%s", ConfigLoader.enableDetailedLogging ? "启用" : "禁用");
    }

    private static void logRegisteredContent() {
        LogUtil.info("卡利亚式附魔 - 正在统计已注册内容");

        int enchantmentCount = CarianStyleEnchantments.getRegisteredCount();
        LogUtil.info("卡利亚式附魔 - 已注册附魔数量：%d", enchantmentCount);

        int potionCount = CarianContent.declaredCount(Registries.MOB_EFFECT);
        LogUtil.info("卡利亚式附魔 - 已注册药水效果数量：%d", potionCount);

        int blockCount = CarianContent.declaredCount(Registries.BLOCK);
        LogUtil.info("卡利亚式附魔 - 已注册方块数量：%d", blockCount);

        int itemCount = CarianContent.declaredCount(Registries.ITEM);
        LogUtil.info("卡利亚式附魔 - 已注册物品数量：%d", itemCount);

        int entityCount = CarianContent.declaredCount(Registries.ENTITY_TYPE);
        LogUtil.info("卡利亚式附魔 - 已注册实体数量：%d", entityCount);

        int totalCount = enchantmentCount + potionCount + blockCount + itemCount + entityCount;
        LogUtil.info("卡利亚式附魔 - 已注册内容总计：%d", totalCount);
    }

    private static void performFinalValidation() {
        LogUtil.debug("卡利亚式附魔 - 正在执行最终验证");

        boolean isValid = true;

        if (CarianStyleEnchantments.getRegisteredCount() == 0) {
            LogUtil.error("卡利亚式附魔 - 错误：没有附魔被注册");
            isValid = false;
        }

        if (!CarianContent.validate()) {
            isValid = false;
        }

        if (isValid) {
            LogUtil.debug("卡利亚式附魔 - 最终验证通过，所有组件已正确初始化");
            LogUtil.info("卡利亚式附魔 - 模组加载完成，祝你游戏愉快！");
        } else {
            LogUtil.error("卡利亚式附魔 - 最终验证失败，部分组件未正确初始化");
            throw new RuntimeException("卡利亚式附魔验证失败");
        }
    }
}
