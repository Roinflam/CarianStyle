package pers.roinflam.carianstyle.config;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.apache.commons.lang3.tuple.Pair;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.base.enchantment.LevelDecay;
import pers.roinflam.carianstyle.utils.Reference;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 卡利亚风格模组配置类
 * Carian Style Mod Configuration Class
 *
 * 统一管理所有配置项
 * Unified management of all configuration items
 * 配置文件位置:config/carianstyle-common.toml
 * Config file location: config/carianstyle-common.toml
 *
 * <p>
 * v2.2修复：bake() 末尾调用 EnchantmentBase.invalidateAllDisabledCaches()，
 * 确保配置热重载后 uninstallEnchantment 黑名单立即生效。
 * </p>
 *
 * <p>
 * v2.3新增：怪物附魔触发开关
 * <ul>
 *   <li>{@link #allowMobTriggerEnchantments}：是否允许非玩家生物（怪物等）触发卡利亚式附魔，默认开启。
 *       关闭后可大幅降低存在大量附魔生物时的服务器开销。</li>
 *   <li>{@link #allowMobTriggerDeathEnchantments}：是否允许非玩家生物触发死亡/濒死类附魔
 *       （包括 DEAD 分类的全部附魔，以及 RECOLLECT 中的 满月/死诞者/时间逆转），默认关闭。
 *       建议保持禁用，避免精英怪/Boss获得不公平的复活和范围反伤能力。</li>
 * </ul>
 * </p>
 *
 * <p>
 * v2.4新增：附魔获取途径平衡开关
 * <ul>
 *   <li>{@link #useVanillaRarityWeight}：是否把模组稀有度映射回原版权重体系，默认开启（即修复生效）。</li>
 *   <li>{@link #allowVillagerBookTrade}：是否允许模组附魔进入村民附魔书交易池，默认关闭（即修复生效）。</li>
 * </ul>
 * 两项的背景与影响详见 {@code EnchantmentBase} 的类注释。
 * </p>
 *
 * <p>
 * v2.5新增（模组 2.2.0）：隐身碰撞箱屏蔽开关
 * <ul>
 *   <li>{@link #hideStealthHitbox}：处于卡利亚式隐身的玩家，其碰撞箱在所有客户端的 F3+B 中都不显示，默认开启。
 *       由服务端决定并逐实体下发，多人游戏中客户端本地的这一项不起作用。
 *       机制详见 {@code StealthHitboxSyncHelper} 的类注释。</li>
 * </ul>
 * </p>
 *
 * <p>
 * 1.21.1（NeoForge）：附魔改成了数据包注册表，本模组的附魔条目和获取途径标签由内置数据包
 * {@code carianstyle:generated} 按这里的配置现场生成。所以配置项的生效时机分三种：
 * <ul>
 *   <li>花费、权重、铁砧花费（{@code enchantingDifficulty}、{@code useVanillaRarityWeight}），以及禁用后铁砧、{@code /enchant}
 *       附不上（{@code uninstallEnchantment} 让附魔条目的适用物品变空）：
 *       写在附魔条目里，注册表只在加载世界时读一次，要<b>重进世界 / 重启服务器</b>；</li>
 *   <li>获取途径（{@code isTreasure*Enchantment}、{@code allowVillagerBookTrade}、{@code uninstallEnchantment}）：
 *       写在附魔标签里，<b>{@code /reload}</b> 或重进世界生效；</li>
 *   <li>其余（禁用后附魔不再起作用、高等级衰减、等级上限、怪物触发开关等）：立即生效。</li>
 * </ul>
 * 内置数据包是必选包，{@code /datapack disable} 会提示成功但关不掉；要改某个附魔请改这里的配置，
 * 或在世界数据包里放同名 JSON 覆盖。
 * </p>
 *
 * @author RoinFlam
 */
public final class ConfigLoader {

    // ==================== 配置规范 ====================

    public static final ModConfigSpec COMMON_CONFIG;
    public static final Common COMMON;

    static {
        ModConfigSpec.Builder COMMON_BUILDER = new ModConfigSpec.Builder();

        COMMON = new Common(COMMON_BUILDER);

        COMMON_CONFIG = COMMON_BUILDER.build();
    }

    /**
     * 通用配置类
     */
    public static class Common {

        // ==================== 日志系统配置 ====================

        public final ModConfigSpec.BooleanValue enableDetailedLogging;

        // ==================== 附魔系统配置 ====================

        public final ModConfigSpec.ConfigValue<List<? extends String>> uninstallEnchantment;
        public final ModConfigSpec.IntValue rockBlasterMaxRange;
        public final ModConfigSpec.BooleanValue rockBlasterSuppressCommonDrops;
        public final ModConfigSpec.BooleanValue rockBlasterDirectDigOnly;
        public final ModConfigSpec.IntValue prayerfulStrikeMaxHealth;

        // ==================== 真伤系统配置 ====================

        public final ModConfigSpec.BooleanValue enableTrueDamage;

        // ==================== 宝藏附魔配置 ====================

        public final ModConfigSpec.BooleanValue isTreasureVeryRareEnchantment;
        public final ModConfigSpec.BooleanValue isTreasureRareEnchantment;
        public final ModConfigSpec.BooleanValue isTreasureUncommonEnchantment;

        // ==================== 游戏平衡配置 ====================

        public final ModConfigSpec.BooleanValue levelLimit;
        public final ModConfigSpec.DoubleValue enchantingDifficulty;

        // ==================== 附魔获取途径平衡配置（v2.4新增） ====================

        public final ModConfigSpec.BooleanValue useVanillaRarityWeight;
        public final ModConfigSpec.BooleanValue allowVillagerBookTrade;

        // ==================== 高等级衰减 ====================

        public final ModConfigSpec.BooleanValue levelDecayEnabled;
        public final ModConfigSpec.IntValue levelDecayThreshold;
        public final ModConfigSpec.ConfigValue<List<? extends String>> levelDecayCurve;
        public final ModConfigSpec.IntValue levelDecayMaxLevel;
        public final ModConfigSpec.BooleanValue levelDecayByMultiple;
        public final ModConfigSpec.BooleanValue levelDecayShowInName;

        // ==================== 怪物附魔触发配置（v2.3新增） ====================

        public final ModConfigSpec.BooleanValue allowMobTriggerEnchantments;
        public final ModConfigSpec.BooleanValue allowMobTriggerDeathEnchantments;

        // ==================== 隐身配置（v2.5新增） ====================

        public final ModConfigSpec.BooleanValue hideStealthHitbox;

        public final ModConfigSpec.IntValue goldenVowVictimMaxLevel;
        public final ModConfigSpec.IntValue goldenVowAttackerMaxLevel;
        public final ModConfigSpec.IntValue erdtreeProtectionMaxLevel;
        public final ModConfigSpec.IntValue incisionMaxLevel;
        public final ModConfigSpec.IntValue incisionLethalRetryInterval;

        public final ModConfigSpec.BooleanValue refreshBurning;

        /**
         * 构造配置
         *
         * @param builder 配置构建器
         */
        public Common(ModConfigSpec.Builder builder) {

            // ========== 日志系统 ==========
            builder.comment("═══════════════════════════════════════════════════════════════")
                    .comment("Logging System Configuration")
                    .comment("日志系统配置")
                    .comment("Client-only HUD / visual settings: config/carianstyle/client_visual.json and visual_toggle.json. Edit them on each client.")
                    .comment("客户端专属 HUD/特效设置：config/carianstyle/client_visual.json 和 visual_toggle.json，请在各玩家客户端修改。")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .push("logging");

            enableDetailedLogging = builder
                    .comment("Enable detailed logging for debugging purposes.")
                    .comment("启用详细日志以便调试。")
                    .comment("When enabled, the mod will output additional debug information.")
                    .comment("启用后，模组会输出额外的调试信息以帮助诊断问题。")
                    .comment("This may slightly impact performance and should be disabled in production.")
                    .comment("这可能会轻微影响性能，在生产环境中应该关闭。")
                    .define("enableDetailedLogging", false);

            builder.pop();

            // ========== 附魔系统 ==========
            builder.comment("")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .comment("Enchantment System Configuration")
                    .comment("附魔系统配置")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .push("enchantment");

            uninstallEnchantment = builder
                    .comment("Fill in the IDs of enchantments you want to disable.")
                    .comment("在此填入你想要禁用注册的附魔ID。")
                    .comment("You can find enchantment IDs in the en_us.json file.")
                    .comment("你可以在 en_us.json 文件中找到相关附魔的ID。")
                    .comment("Example: [\"scarlet_rot\", \"doomed_death\"]")
                    .comment("示例: [\"scarlet_rot\", \"doomed_death\"]")
                    .comment("Disabled enchantments stop working at once; enchanting table / loot / trade availability follows after /reload or re-entering the world;")
                    .comment("anvils and /enchant stop accepting them after re-entering the world.")
                    .comment("禁用后附魔立即不再起作用；附魔台、战利品、交易里不再出现，要 /reload 或重进世界后生效；")
                    .comment("铁砧和 /enchant 不再能附上它，要重进世界后生效。")
                    .comment("The generated data pack \"carianstyle:generated\" cannot be disabled; change this config or override with a same-named JSON instead.")
                    .comment("内置数据包 carianstyle:generated 不能关闭（/datapack disable 无效），要调整请改本配置，或用同名 JSON 覆盖。")
                    .defineListAllowEmpty("uninstallEnchantment", Collections.emptyList(), () -> "", obj -> obj instanceof String);

            rockBlasterMaxRange = builder
                    .comment("The maximum mining radius of the Rock Blaster Enchantment.")
                    .comment("碎岩者附魔的最大挖掘半径。")
                    .comment("Higher values allow faster mining but may cause lag.")
                    .comment("更高的值允许更快的挖掘，但可能导致卡顿。")
                    .defineInRange("rockBlasterMaxRange", 10, 0, 20);

            rockBlasterSuppressCommonDrops = builder
                    .comment("When enabled, Rock Blaster will not drop items for common stone-type blocks.")
                    .comment("启用后，碎岩者破坏常见石头类方块时不会掉落物品，以减少掉落物造成的卡顿。")
                    .comment("Affected blocks: stone, cobblestone, deepslate, cobbled_deepslate, granite, diorite,")
                    .comment("andesite, tuff, calcite, smooth_basalt, gravel, netherrack, basalt, blackstone, end_stone")
                    .comment("受影响方块：石头、圆石、深板岩、花岗岩、闪长岩、安山岩、凝灰岩、方解石、")
                    .comment("平滑玄武岩、沙砾、地狱岩、玄武岩、黑石、末地石")
                    .define("rockBlasterSuppressCommonDrops", false);

            rockBlasterDirectDigOnly = builder
                    .comment("When enabled, Rock Blaster only chains from the block a player breaks by hand.")
                    .comment("启用后，碎岩者只从玩家亲手挖掉的那一格方块开始连带挖掘。")
                    .comment("Blocks broken by area-mining tools, vein-mining features or machines of other mods no longer start chains of their own,")
                    .comment("其他模组的范围挖掘工具、连锁挖掘功能或机器破坏的方块不再各自引发连带挖掘，")
                    .comment("which prevents the mining volume from multiplying and causing lag.")
                    .comment("以免挖掘量成倍叠加造成卡顿。")
                    .define("rockBlasterDirectDigOnly", true);

            prayerfulStrikeMaxHealth = builder
                    .comment("Set the maximum stackable life limit for the Prayer Strike Enchantment.")
                    .comment("设置祈祷打击附魔的最大可叠加生命值上限。")
                    .defineInRange("prayerfulStrikeMaxHealth", 1000, 0, 1000000);

            builder.pop();

            // ========== 真伤系统 ==========
            builder.comment("")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .comment("True Damage System Configuration")
                    .comment("真伤系统配置")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .push("trueDamage");

            enableTrueDamage = builder
                    .comment("Enable the advanced true damage system.")
                    .comment("启用高级真伤系统。")
                    .comment("When enabled, the mod will use complex field detection to bypass armor and protection.")
                    .comment("启用后，模组会使用复杂的字段检测来绕过护甲和保护。")
                    .comment("When disabled, the mod will use simple setHealth method (may not work on some modded entities).")
                    .comment("禁用后，模组会使用简单的setHealth方法（可能对某些模组生物无效）。")
                    .comment("Recommended: true (default)")
                    .comment("推荐: true（默认）")
                    .define("enableTrueDamage", true);

            builder.pop();

            // ========== 宝藏附魔配置 ==========
            builder.comment("")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .comment("Treasure Enchantment Configuration")
                    .comment("宝藏附魔配置")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .push("treasure");

            isTreasureVeryRareEnchantment = builder
                    .comment("Convert all Very Rare enchantments to Treasure enchantments.")
                    .comment("将所有超稀有(Very Rare)级别的附魔变为宝藏附魔。")
                    .comment("Treasure enchantments cannot be obtained from enchanting tables.")
                    .comment("宝藏附魔无法从附魔台获得，只能从战利品中获取。")
                    .comment("Takes effect after /reload or re-entering the world.")
                    .comment("修改后 /reload 或重进世界生效。")
                    .define("isTreasureVeryRareEnchantment", false);

            isTreasureRareEnchantment = builder
                    .comment("Convert all Rare enchantments to Treasure enchantments.")
                    .comment("将所有稀有(Rare)级别的附魔变为宝藏附魔。")
                    .comment("Takes effect after /reload or re-entering the world.")
                    .comment("修改后 /reload 或重进世界生效。")
                    .define("isTreasureRareEnchantment", false);

            isTreasureUncommonEnchantment = builder
                    .comment("Convert all Uncommon enchantments to Treasure enchantments.")
                    .comment("将所有罕见(Uncommon)级别的附魔变为宝藏附魔。")
                    .comment("Takes effect after /reload or re-entering the world.")
                    .comment("修改后 /reload 或重进世界生效。")
                    .define("isTreasureUncommonEnchantment", false);

            builder.pop();

            // ========== 游戏平衡配置 ==========
            builder.comment("")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .comment("Game Balance Configuration")
                    .comment("游戏平衡配置")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .push("balance");

            levelLimit = builder
                    .comment("Limit some enchantments to prevent overpowered effects.")
                    .comment("为某些附魔在超过等级上限后设置限制，以防止过于无敌。")
                    .define("levelLimit", false);

            enchantingDifficulty = builder
                    .comment("Set the difficulty multiplier for enchantments.")
                    .comment("设置附魔的难度倍率。")
                    .comment("1.0 is the default difficulty.")
                    .comment("1.0 是默认难度。")
                    .comment("Takes effect after re-entering the world or restarting the server.")
                    .comment("修改后要重进世界或重启服务器才生效（附魔花费写在注册表里，只在加载世界时读取）。")
                    .defineInRange("enchantingDifficulty", 1.0, 0.1, 10.0);

            // ---------- v2.4新增：附魔台候选权重 ----------
            useVanillaRarityWeight = builder
                    .comment("Map CarianStyle enchantment rarities onto the vanilla weight system.")
                    .comment("将卡利亚式附魔的稀有度映射到原版的权重体系。")
                    .comment("Vanilla picks enchanting-table candidates by weight:")
                    .comment("原版附魔台按权重加权抽取候选附魔：")
                    .comment("COMMON=10, UNCOMMON=5, RARE=2, VERY_RARE=1")
                    .comment("Without this, every CarianStyle enchantment registers as COMMON (weight 10),")
                    .comment("关闭时所有卡利亚式附魔都以 COMMON（权重 10）注册，")
                    .comment("i.e. as common as Efficiency / Protection / Sharpness, which floods the table")
                    .comment("即与「效率 / 保护 / 锋利」同档，会把原版附魔挤出附魔台候选池。")
                    .comment("and crowds vanilla enchantments out of the candidate pool.")
                    .comment("SIDE EFFECT: anvil combine cost also reads rarity (1x/2x/4x/8x),")
                    .comment("副作用：铁砧合成花费同样读取稀有度（1/2/4/8 倍率），")
                    .comment("so Rare and Very Rare enchantments become more expensive on the anvil.")
                    .comment("因此 Rare 与 Very Rare 档的附魔在铁砧上会变贵。")
                    .comment("Set to false to restore the old behaviour (everything weight 10).")
                    .comment("设为 false 可恢复旧行为（全部权重 10）。")
                    .comment("Takes effect after re-entering the world or restarting the server.")
                    .comment("修改后要重进世界或重启服务器才生效。")
                    .comment("Default: true")
                    .comment("默认值：true")
                    .define("useVanillaRarityWeight", true);

            // ---------- v2.4新增：村民附魔书交易池 ----------
            allowVillagerBookTrade = builder
                    .comment("Allow CarianStyle enchantments to appear in librarian enchanted book trades.")
                    .comment("是否允许卡利亚式附魔出现在图书管理员的附魔书交易中。")
                    .comment("WARNING: vanilla picks trade books UNIFORMLY at random from every tradeable")
                    .comment("警告：原版是从所有可交易附魔里【等概率】随机抽一本，完全不看稀有度权重。")
                    .comment("enchantment, ignoring rarity weights entirely. Enabling this adds 100+ entries")
                    .comment("启用后会往原版约 40 个可交易附魔的池子里塞进一百多个条目，")
                    .comment("to a pool of roughly 40, cutting the odds of rolling Mending to about a quarter.")
                    .comment("「经验修补」的出现概率会掉到原来的四分之一左右。")
                    .comment("This does NOT affect enchanting tables or loot chests.")
                    .comment("此选项不影响附魔台与战利品箱的获取途径。")
                    .comment("Takes effect after /reload or re-entering the world.")
                    .comment("修改后 /reload 或重进世界生效。")
                    .comment("Default: false (block)")
                    .comment("默认值：false（拦截）")
                    .define("allowVillagerBookTrade", false);

            builder.pop();

            // ========== 高等级衰减 ==========
            builder.comment("")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .comment("High Level Decay")
                    .comment("高等级衰减：附魔等级超过阈值后，实际生效的等级按曲线打折")
                    .comment("Only affects CarianStyle enchantments. Levels at or below the threshold are untouched,")
                    .comment("只影响本模组的附魔。等级不超过阈值时原样生效，")
                    .comment("and one more level never makes an enchantment weaker.")
                    .comment("并且多一级永远不会变弱。")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .push("levelDecay");

            levelDecayEnabled = builder
                    .comment("Enable high level decay. Default: false")
                    .comment("是否开启高等级衰减。默认 false（关）")
                    .define("enabled", false);

            levelDecayThreshold = builder
                    .comment("Decay starts above this level. 0 = each enchantment's own max level (1 / 3 / 5).")
                    .comment("超过这个等级才开始衰减。0 = 用每个附魔自己的等级上限（1 / 3 / 5 级）；")
                    .comment("a positive number applies the same threshold to every enchantment.")
                    .comment("填正数则所有附魔统一用这个等级。")
                    .comment("Note: on 1.21.1 an enchantment level can be at most 255, so a threshold above 255 never triggers.")
                    .comment("注意：1.21.1 附魔等级最高 255，阈值填 255 以上等于永远不衰减。")
                    .defineInRange("threshold", 0, 0, 10000);

            levelDecayByMultiple = builder
                    .comment("true (default): curve points are written as multiples of the threshold, so every enchantment")
                    .comment("true（默认）：曲线的横坐标写「阈值的几倍」，上限 1 / 3 / 5 级的附魔削弱幅度一致；")
                    .comment("is reduced by the same proportion whatever its max level (1 / 3 / 5).")
                    .comment("false: curve points are actual levels shared by every enchantment; enchantments with a")
                    .comment("false：横坐标直接写实际等级，所有附魔共用；上限低的附魔会削得更少")
                    .comment("lower max level are then reduced less (level 10 is 9x the max of a level-1 enchantment).")
                    .comment("（同样 10 级，对上限 1 级的附魔是满级的 10 倍，对上限 5 级的只是 2 倍）。")
                    .define("byMultiple", true);

            levelDecayCurve = builder
                    .comment("Curve points as \"multiple:percent\" (or \"level:percent\" when byMultiple = false):")
                    .comment("曲线点，写成「倍数:百分比」（byMultiple = false 时是「等级:百分比」），")
                    .comment("once the level reaches threshold x multiple, effective level = level x percent.")
                    .comment("意思是等级到了「阈值 × 倍数」时，实际生效等级 = 等级 × 百分比。倍数可以写小数，比如 1.5。")
                    .comment("Between points the effective level is interpolated linearly; past the last point it keeps")
                    .comment("两点之间平滑过渡；超过最后一个点后，每多一级的增量和最后一段相同（最后一段越平缓，")
                    .comment("growing at the slope of the last segment. Points at or below the threshold are ignored.")
                    .comment("极端等级涨得越慢）。不超过阈值的点不起作用。")
                    .comment("Default, for a max level 5 enchantment: 10->9, 20->15, 30->20, 50->25, 75->30, 100->33, 200->40")
                    .comment("默认效果，上限 5 级的附魔：10 级 → 9，20 → 15，30 → 20，50 → 25，75 → 30，100 → 33，200 → 40；")
                    .comment("for a max level 3 enchantment: 6->5, 12->9, 30->15, 60->20; max level 1: 2->2, 10->5, 100->12")
                    .comment("上限 3 级：6 → 5，12 → 9，30 → 15，60 → 20；上限 1 级：2 → 2，10 → 5，100 → 12")
                    .comment("Another option, harsher early and looser late: [\"2:80\", \"5:70\", \"10:60\", \"15:50\", \"20:40\"]")
                    .comment("另一种写法（前段更狠、满级 10 倍以后比默认松）：[\"2:80\", \"5:70\", \"10:60\", \"15:50\", \"20:40\"]（上限 5 级的附魔 10 级 → 8，100 级 → 40）")
                    .defineListAllowEmpty("curve", LevelDecay.DEFAULT_CURVE, () -> "", obj -> obj instanceof String);

            levelDecayMaxLevel = builder
                    .comment("Hard cap on the effective level after decay. 0 = no cap.")
                    .comment("衰减后实际生效等级的硬上限，0 = 不封顶。指令刷出 32767 级之类时用得上。")
                    .comment("Note: on 1.21.1 an enchantment level can be at most 255, so a cap above 255 never triggers.")
                    .comment("注意：1.21.1 附魔等级最高 255，上限填 255 以上等于不封顶。")
                    .defineInRange("maxLevel", 0, 0, 100000);

            levelDecayShowInName = builder
                    .comment("Append the effective level to enchantment names, e.g. \"(effective 25)\". Default: true")
                    .comment("附魔名后面显示实际生效等级，例如「（生效 25 级）」。默认 true（显示）；只在衰减开着且这一级会被打折时出现")
                    .define("showInName", true);

            builder.pop();

            // ========== 怪物附魔触发配置（v2.3新增） ==========
            builder.comment("")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .comment("Mob Enchantment Trigger Configuration")
                    .comment("怪物附魔触发配置")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .push("mobTrigger");

            allowMobTriggerEnchantments = builder
                    .comment("Allow non-player entities (mobs) to trigger CarianStyle enchantments.")
                    .comment("是否允许非玩家生物（如怪物）触发卡利亚式附魔。")
                    .comment("Disabling this can significantly reduce server load when many enchanted mobs are present.")
                    .comment("禁用后可大幅降低存在大量附魔生物时的服务器开销，因为会跳过对怪物装备槽位的附魔扫描。")
                    .comment("Note: This only blocks enchantments routed through the central event handler.")
                    .comment("注意：仅拦截走中央事件处理器（EnchantmentEventHandler）路径的附魔触发。")
                    .comment("Enchantments using their own @SubscribeEvent listeners may still trigger on mobs.")
                    .comment("使用独立 @SubscribeEvent 监听器的附魔（部分附魔）仍可能在怪物身上触发。")
                    .comment("Default: true (allow)")
                    .comment("默认值：true（允许）")
                    .define("allowMobTriggerEnchantments", true);

            allowMobTriggerDeathEnchantments = builder
                    .comment("Allow non-player entities to trigger death / last-stand enchantments.")
                    .comment("是否允许非玩家生物触发死亡/濒死类附魔。")
                    .comment("Covers all DEAD-category enchantments (Scarlet Aeonia, Frenzied Spread, Greatblade Phalanx,")
                    .comment("Ancient Dragon Lightning) and the death-triggered RECOLLECT-category enchantments")
                    .comment("(Full Moon, Living Corpse, Time Reversal).")
                    .comment("覆盖所有 DEAD 分类附魔（猩红艾奥尼亚、发狂扩散、巨剑阵、古龙雷击）")
                    .comment("以及 RECOLLECT 分类中的濒死触发型附魔（满月、死诞者、时间逆转）。")
                    .comment("Recommended to keep disabled to prevent boss/elite mobs from gaining unfair revival/AOE abilities.")
                    .comment("建议保持禁用，避免精英怪/Boss获得不公平的复活和范围反伤能力，防止玩家被打破防。")
                    .comment("Note: This only applies when allowMobTriggerEnchantments is enabled.")
                    .comment("注意：仅当 allowMobTriggerEnchantments 启用时此选项才生效。")
                    .comment("Default: false (block)")
                    .comment("默认值：false（拦截）")
                    .define("allowMobTriggerDeathEnchantments", false);

            builder.pop();

            // ========== 隐身配置（v2.5新增） ==========
            builder.comment("")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .comment("Stealth Configuration")
                    .comment("隐身配置")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .push("stealth");

            hideStealthHitbox = builder
                    .comment("Hide the hitbox (F3+B) of players under CarianStyle stealth on every client.")
                    .comment("是否让处于卡利亚式隐身状态的玩家，其碰撞箱在所有客户端的 F3+B 中都不显示。")
                    .comment("Stealth only hides the player model; vanilla F3+B still draws the hitbox,")
                    .comment("隐身只会隐藏玩家模型，原版 F3+B 仍会画出碰撞箱，")
                    .comment("so anyone can see through stealth in PvP just by pressing F3+B.")
                    .comment("PvP 中任何人按一下 F3+B 就能看穿隐身。")
                    .comment("Decided by the server and synced to clients; in multiplayer a client's own value has no effect.")
                    .comment("由服务端决定并同步给客户端；多人游戏中客户端本地的这一项不起作用。")
                    .comment("Can be changed while the server is running; players already in stealth follow within half a second.")
                    .comment("可在服务器运行中修改，正在隐身的玩家会在半秒内跟上新设置。")
                    .comment("Default: true (hidden)")
                    .comment("默认值：true（隐藏）")
                    .define("hideStealthHitbox", true);

            builder.pop();

            builder.comment("Effect level caps", "效果等级上限",
                    "Caps the effective level regardless of the source. Set to 0 for no limit.",
                    "限制各类来源的效果参与计算时的等级。0 表示不限制。")
                    .push("effectLevelCap");

            goldenVowVictimMaxLevel = builder
                    .comment("Each level reduces damage taken by 10%.",
                            "每级减少 10% 所受伤害。")
                    .defineInRange("goldenVowVictimMaxLevel", 0, 0, 255);

            goldenVowAttackerMaxLevel = builder
                    .comment("Each level increases damage dealt by 15%.",
                            "每级增加 15% 造成的伤害。")
                    .defineInRange("goldenVowAttackerMaxLevel", 0, 0, 255);

            erdtreeProtectionMaxLevel = builder
                    .comment("Each level reduces damage from non-living sources by 20%.",
                            "伤害来源并非生物时，每级减少 20% 所受伤害。")
                    .defineInRange("erdtreeProtectionMaxLevel", 0, 0, 255);

            incisionMaxLevel = builder
                    .comment("Limits the effects of Seppuku on attack damage, attack speed, armor and armor toughness.",
                            "限制切腹对攻击力、攻击速度、护甲值和护甲韧性的影响。")
                    .defineInRange("incisionMaxLevel", 0, 0, 255);

            builder.pop();

            builder.comment("Seppuku", "切腹",
                    "Lethal damage settings for Seppuku.",
                    "切腹的致命伤害设置。")
                    .push("incision");

            incisionLethalRetryInterval = builder
                    .comment("Ticks between lethal hits if the target survives. The default is 10 ticks. Set to 1 to retry every tick.",
                            "目标承受切腹的致命伤害后仍存活时，再次结算前等待的游戏刻数。默认 10 刻，设为 1 则每刻结算。")
                    .defineInRange("lethalRetryInterval", 10, 1, 200);

            builder.pop();

            builder.comment("Burning", "燃烧",
                    "Applies to Destined Death, Blade of Death, Black Flame Blade, Unendurable Frenzy and Frenzied Burst.",
                    "适用于命定之死、死亡刀刃、黑焰刀刃、难耐癫火和划空癫火。")
                    .push("burning");

            refreshBurning = builder
                    .comment("Repeat hits by the same attacker with the same enchantment replace the previous burn and restart its duration. Burns stack by default.",
                            "同一攻击者以同一附魔再次命中时，新燃烧替换旧燃烧并重新计时。默认关闭，燃烧可以叠加。")
                    .define("refreshInsteadOfStack", false);

            builder.pop();
        }
    }

    // ==================== 便捷访问属性 ====================

    /** 是否启用详细日志 */
    public static boolean enableDetailedLogging = false;

    /** 禁用的附魔ID列表 */
    public static String[] uninstallEnchantment = new String[0];

    /**
     * 配置版本号：每次 {@link #bake()} 同步完静态字段后加一，0 表示配置还没加载过。
     * {@code EnchantmentBase#isDisabled()} 用它判断自己缓存的禁用状态是不是过期了。
     */
    private static final AtomicInteger BAKE_GENERATION = new AtomicInteger();

    /** 碎岩者最大范围 */
    public static int rockBlasterMaxRange = 10;

    /** 碎岩者是否抑制常见石头掉落物 */
    public static boolean rockBlasterSuppressCommonDrops = false;

    /** 碎岩者是否只从玩家亲手挖掉的方块连带挖 */
    public static boolean rockBlasterDirectDigOnly = true;

    /** 祈祷打击最大生命值 */
    public static int prayerfulStrikeMaxHealth = 1000;

    /** 是否启用高级真伤系统 */
    public static boolean enableTrueDamage = true;

    /** 超稀有附魔是否为宝藏 */
    public static boolean isTreasureVeryRaryEnchantment = false;

    /** 稀有附魔是否为宝藏 */
    public static boolean isTreasureRaryEnchantment = false;

    /** 罕见附魔是否为宝藏 */
    public static boolean isTreasureUncommonEnchantment = false;

    /** 是否启用等级限制 */
    public static boolean levelLimit = false;

    /** 附魔难度倍率 */
    public static double enchantingDifficulty = 1.0;

    /**
     * 是否把模组稀有度映射到原版权重体系（v2.4新增）
     * <p>
     * 默认 true。原版附魔台按 {@code getRarity().getWeight()} 加权抽取候选
     * （COMMON=10、UNCOMMON=5、RARE=2、VERY_RARE=1），
     * 而 {@code EnchantmentBase} 的主构造函数只能在 super() 阶段传占位值 COMMON，
     * 若不做映射，全部模组附魔都是权重 10，会把原版附魔挤出候选池。
     * </p>
     * <p>
     * 副作用：铁砧合成花费同样读取稀有度，Rare / Very Rare 档会变贵。
     * 设为 false 可恢复旧行为。
     * </p>
     */
    public static boolean useVanillaRarityWeight = true;

    /**
     * 是否允许模组附魔进入村民附魔书交易池（v2.4新增）
     * <p>
     * 默认 false。1.20.1 的 {@code VillagerTrades.EnchantBookForEmeralds}
     * 是从所有 {@code isTradeable()} 为 true 的附魔里<b>等概率</b>抽取，不看权重。
     * 一百多个模组附魔全部可交易会把原版约 40 个的池子撑到 150+，
     * 导致「经验修补」等原版关键附魔的出现概率掉到原来的四分之一左右。
     * </p>
     * <p>
     * 不影响附魔台与战利品箱的获取途径。
     * </p>
     */
    public static boolean allowVillagerBookTrade = false;

    /**
     * 是否允许非玩家生物触发卡利亚式附魔
     * <p>
     * 默认 true（允许）。关闭后可大幅降低存在大量附魔怪物时的服务器开销，
     * 因为 EnchantmentEventHandler 会在伤害事件扫描入口直接跳过非玩家持有者。
     * </p>
     * <p>
     * 注意：仅作用于走中央事件处理器路径的附魔。部分使用独立 @SubscribeEvent
     * 监听器的附魔不受此开关影响。
     * </p>
     */
    public static boolean allowMobTriggerEnchantments = true;

    /**
     * 是否允许非玩家生物触发死亡/濒死类附魔
     * <p>
     * 默认 false（拦截）。覆盖范围：
     * <ul>
     *   <li>所有 DEAD 分类附魔（猩红艾奥尼亚、发狂扩散、巨剑阵、古龙雷击）</li>
     *   <li>RECOLLECT 分类中的濒死触发型附魔（满月、死诞者、时间逆转）</li>
     * </ul>
     * </p>
     * <p>
     * 建议保持禁用，避免精英怪/Boss获得复活、范围反伤等过强能力，防止玩家"被打破防"。
     * </p>
     * <p>
     * 仅当 {@link #allowMobTriggerEnchantments} 为 true 时才会被检查；
     * 若通用开关为 false，则死亡类附魔自然也不会触发。
     * </p>
     */
    public static boolean allowMobTriggerDeathEnchantments = false;

    /**
     * 是否对所有客户端隐藏隐身玩家的碰撞箱（v2.5新增）
     * <p>
     * 默认 true。只在服务端读取：由 {@code StealthHitboxSyncHelper} 据此决定
     * 是否给隐身玩家挂上碰撞箱屏蔽序列号，客户端只认序列号、不读本字段。
     * </p>
     */
    public static boolean hideStealthHitbox = true;

    public static int goldenVowVictimMaxLevel = 0;
    public static int goldenVowAttackerMaxLevel = 0;
    public static int erdtreeProtectionMaxLevel = 0;
    public static int incisionMaxLevel = 0;
    public static int incisionLethalRetryInterval = 10;

    public static boolean refreshBurning = false;

    // level 是 amplifier + 1；cap 为 0 表示不限
    public static int capEffectLevel(int level, int cap) {
        return cap > 0 ? Math.min(level, cap) : level;
    }

    /**
     * 从配置规范同步到静态字段
     * <p>
     * 在配置加载或修改后调用。
     * v2.2修复：末尾清除所有附魔的禁用状态缓存，确保黑名单变更立即生效。
     * v2.3新增：同步两个怪物附魔触发开关。
     * v2.4新增：同步权重映射与村民交易两个开关。
     * v2.5新增：同步隐身碰撞箱屏蔽开关。
     * </p>
     */
    public static void bake() {
        enableDetailedLogging = COMMON.enableDetailedLogging.get();

        List<? extends String> enchList = COMMON.uninstallEnchantment.get();
        uninstallEnchantment = enchList.toArray(new String[0]);

        rockBlasterMaxRange = COMMON.rockBlasterMaxRange.get();
        rockBlasterSuppressCommonDrops = COMMON.rockBlasterSuppressCommonDrops.get();
        rockBlasterDirectDigOnly = COMMON.rockBlasterDirectDigOnly.get();
        prayerfulStrikeMaxHealth = COMMON.prayerfulStrikeMaxHealth.get();

        enableTrueDamage = COMMON.enableTrueDamage.get();

        isTreasureVeryRaryEnchantment = COMMON.isTreasureVeryRareEnchantment.get();
        isTreasureRaryEnchantment = COMMON.isTreasureRareEnchantment.get();
        isTreasureUncommonEnchantment = COMMON.isTreasureUncommonEnchantment.get();

        levelLimit = COMMON.levelLimit.get();
        enchantingDifficulty = COMMON.enchantingDifficulty.get();

        LevelDecay.bake(COMMON.levelDecayEnabled.get(), COMMON.levelDecayThreshold.get(),
                COMMON.levelDecayByMultiple.get(), COMMON.levelDecayMaxLevel.get(),
                COMMON.levelDecayCurve.get(), COMMON.levelDecayShowInName.get());

        // v2.4新增：同步附魔获取途径平衡开关
        useVanillaRarityWeight = COMMON.useVanillaRarityWeight.get();
        allowVillagerBookTrade = COMMON.allowVillagerBookTrade.get();

        // v2.3新增：同步怪物附魔触发开关
        allowMobTriggerEnchantments = COMMON.allowMobTriggerEnchantments.get();
        allowMobTriggerDeathEnchantments = COMMON.allowMobTriggerDeathEnchantments.get();

        // v2.5新增：同步隐身碰撞箱屏蔽开关
        hideStealthHitbox = COMMON.hideStealthHitbox.get();

        goldenVowVictimMaxLevel = COMMON.goldenVowVictimMaxLevel.get();
        goldenVowAttackerMaxLevel = COMMON.goldenVowAttackerMaxLevel.get();
        erdtreeProtectionMaxLevel = COMMON.erdtreeProtectionMaxLevel.get();
        incisionMaxLevel = COMMON.incisionMaxLevel.get();
        incisionLethalRetryInterval = COMMON.incisionLethalRetryInterval.get();

        refreshBurning = COMMON.refreshBurning.get();

        // 静态字段全部换完再递增版本号：isDisabled() 读到新版本号时一定能看到新的 uninstallEnchantment
        BAKE_GENERATION.incrementAndGet();

        // v2.2修复：清除所有附魔的禁用状态缓存
        // 确保 uninstallEnchantment 配置变更后，isDisabled() 会重新计算
        EnchantmentBase.invalidateAllDisabledCaches();
    }

    /**
     * 配置版本号，0 表示配置还没加载过（详见 {@link #BAKE_GENERATION}）。
     */
    public static int bakeGeneration() {
        return BAKE_GENERATION.get();
    }

    /**
     * uninstallEnchantment 里有没有写到这个附魔。
     * <p>
     * <b>问题：</b>以前是拿注解 id 和配置项做 {@code equals}，只认一模一样的 {@code prayerful_strike}。
     * 下面这些写法都会悄无声息地不生效，「禁用」的附魔照样能从战利品、附魔台里出来，日志里也没有任何提示：
     * <ul>
     *   <li>带命名空间：{@code carianstyle:prayerful_strike}（/enchant、/give 指令里写的，物品 NBT 里存的，都是这种）</li>
     *   <li>大小写不同、首尾多了空格</li>
     *   <li>照着示例 {@code ["scarlet_rot", "doomed_death"]}，把引号、方括号一起填进了配置界面的一格，
     *       或者在一格里用逗号写了好几个</li>
     *   <li>照着注释去 en_us.json 里找，抄成了键名 {@code enchantment.carianstyle.prayerful_strike}</li>
     * </ul>
     * </p>
     * <p>
     * <b>现在：</b>每一项按逗号拆开，去掉首尾的空白、引号、方括号，转小写，
     * 再去掉 {@code carianstyle:} 或 {@code enchantment.carianstyle.} 前缀后比较。
     * 附魔 id 只由小写字母、数字和下划线组成，不会含这些字符，所以放宽之后不会误伤别的附魔；
     * 别的命名空间（如 {@code minecraft:xxx}）仍然对不上。
     * </p>
     *
     * @param id 附魔注解里的 id（即注册名的路径部分），如 {@code prayerful_strike}
     */
    public static boolean isEnchantmentUninstalled(String id) {
        String[] list = uninstallEnchantment;
        if (list == null || list.length == 0 || id == null) {
            return false;
        }
        for (String entry : list) {
            if (entryNamesEnchantment(entry, id)) {
                return true;
            }
        }
        return false;
    }

    /**
     * uninstallEnchantment 的某一项是否写到了这个附魔，规则同 {@link #isEnchantmentUninstalled(String)}。
     */
    public static boolean entryNamesEnchantment(String entry, String id) {
        if (entry == null || id == null) {
            return false;
        }
        for (String part : entry.split("[,，]")) {
            if (id.equals(normalizeEnchantmentId(part))) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeEnchantmentId(String raw) {
        int begin = 0;
        int end = raw.length();
        while (begin < end && isIdWrapper(raw.charAt(begin))) {
            begin++;
        }
        while (end > begin && isIdWrapper(raw.charAt(end - 1))) {
            end--;
        }
        String id = raw.substring(begin, end).toLowerCase(Locale.ROOT);
        String namespace = Reference.MOD_ID + ":";
        String langKey = "enchantment." + Reference.MOD_ID + ".";
        if (id.startsWith(namespace)) {
            return id.substring(namespace.length());
        }
        if (id.startsWith(langKey)) {
            return id.substring(langKey.length());
        }
        return id;
    }

    private static boolean isIdWrapper(char c) {
        return Character.isWhitespace(c) || c == '"' || c == '\'' || c == '[' || c == ']' || c == '“' || c == '”';
    }

    /**
     * 配置文件加载或重载完成后调（平台的配置事件里转过来，本模组的 COMMON 配置才调）。
     * <p>
     * 重载可能发生在文件监视线程上，{@link #bake()} 先换数组、再递增版本号，读的一侧按版本号判断要不要重算。
     * </p>
     */
    public static void onLoaded() {
        bake();
    }

    // 私有构造函数，防止实例化
    private ConfigLoader() {
    }
}
