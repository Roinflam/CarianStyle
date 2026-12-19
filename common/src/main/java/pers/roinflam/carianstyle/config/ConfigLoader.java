package pers.roinflam.carianstyle.config;

import net.minecraftforge.common.ForgeConfigSpec;
import org.apache.commons.lang3.tuple.Pair;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.base.enchantment.LevelDecay;
import pers.roinflam.carianstyle.utils.Reference;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

public final class ConfigLoader {

    public static final ForgeConfigSpec COMMON_CONFIG;
    public static final Common COMMON;

    static {
        ForgeConfigSpec.Builder COMMON_BUILDER = new ForgeConfigSpec.Builder();

        COMMON = new Common(COMMON_BUILDER);

        COMMON_CONFIG = COMMON_BUILDER.build();
    }

    public static class Common {

        public final ForgeConfigSpec.BooleanValue enableDetailedLogging;

        public final ForgeConfigSpec.ConfigValue<List<? extends String>> uninstallEnchantment;
        public final ForgeConfigSpec.IntValue rockBlasterMaxRange;
        public final ForgeConfigSpec.BooleanValue rockBlasterSuppressCommonDrops;
        public final ForgeConfigSpec.BooleanValue rockBlasterDirectDigOnly;
        public final ForgeConfigSpec.IntValue prayerfulStrikeMaxHealth;

        public final ForgeConfigSpec.BooleanValue enableTrueDamage;

        public final ForgeConfigSpec.BooleanValue isTreasureVeryRareEnchantment;
        public final ForgeConfigSpec.BooleanValue isTreasureRareEnchantment;
        public final ForgeConfigSpec.BooleanValue isTreasureUncommonEnchantment;

        public final ForgeConfigSpec.BooleanValue levelLimit;
        public final ForgeConfigSpec.DoubleValue enchantingDifficulty;

        public final ForgeConfigSpec.BooleanValue useVanillaRarityWeight;
        public final ForgeConfigSpec.BooleanValue allowVillagerBookTrade;

        public final ForgeConfigSpec.BooleanValue levelDecayEnabled;
        public final ForgeConfigSpec.IntValue levelDecayThreshold;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> levelDecayCurve;
        public final ForgeConfigSpec.IntValue levelDecayMaxLevel;
        public final ForgeConfigSpec.BooleanValue levelDecayByMultiple;
        public final ForgeConfigSpec.BooleanValue levelDecayShowInName;

        public final ForgeConfigSpec.BooleanValue allowMobTriggerEnchantments;
        public final ForgeConfigSpec.BooleanValue allowMobTriggerDeathEnchantments;

        public final ForgeConfigSpec.BooleanValue hideStealthHitbox;

        public final ForgeConfigSpec.IntValue goldenVowVictimMaxLevel;
        public final ForgeConfigSpec.IntValue goldenVowAttackerMaxLevel;
        public final ForgeConfigSpec.IntValue erdtreeProtectionMaxLevel;
        public final ForgeConfigSpec.IntValue incisionMaxLevel;
        public final ForgeConfigSpec.IntValue incisionLethalRetryInterval;

        public final ForgeConfigSpec.BooleanValue refreshBurning;

        public Common(ForgeConfigSpec.Builder builder) {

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
                    .defineList("uninstallEnchantment", Collections.emptyList(), obj -> obj instanceof String);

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
                    .define("isTreasureVeryRareEnchantment", false);

            isTreasureRareEnchantment = builder
                    .comment("Convert all Rare enchantments to Treasure enchantments.")
                    .comment("将所有稀有(Rare)级别的附魔变为宝藏附魔。")
                    .define("isTreasureRareEnchantment", false);

            isTreasureUncommonEnchantment = builder
                    .comment("Convert all Uncommon enchantments to Treasure enchantments.")
                    .comment("将所有罕见(Uncommon)级别的附魔变为宝藏附魔。")
                    .define("isTreasureUncommonEnchantment", false);

            builder.pop();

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
                    .defineInRange("enchantingDifficulty", 1.0, 0.1, 10.0);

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
                    .comment("Default: true")
                    .comment("默认值：true")
                    .define("useVanillaRarityWeight", true);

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
                    .comment("Default: false (block)")
                    .comment("默认值：false（拦截）")
                    .define("allowVillagerBookTrade", false);

            builder.pop();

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
                    .defineList("curve", LevelDecay.DEFAULT_CURVE, obj -> obj instanceof String);

            levelDecayMaxLevel = builder
                    .comment("Hard cap on the effective level after decay. 0 = no cap.")
                    .comment("衰减后实际生效等级的硬上限，0 = 不封顶。指令刷出 32767 级之类时用得上。")
                    .defineInRange("maxLevel", 0, 0, 100000);

            levelDecayShowInName = builder
                    .comment("Append the effective level to enchantment names, e.g. \"(effective 25)\". Default: true")
                    .comment("附魔名后面显示实际生效等级，例如「（生效 25 级）」。默认 true（显示）；只在衰减开着且这一级会被打折时出现")
                    .define("showInName", true);

            builder.pop();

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

            builder.comment("")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .comment("Effect Level Caps")
                    .comment("效果等级上限")
                    .comment("═══════════════════════════════════════════════════════════════")
                    .comment("Caps the level these effects count as, whatever gave them (other mods, commands, beacons).")
                    .comment("限制以下效果参与计算的等级，不论效果来自哪里（其他模组、指令等）。")
                    .comment("Enchantments of this mod already cap the levels they give; this only matters when")
                    .comment("本模组附魔给出的效果等级本身已有上限，这里只在别的途径给出更高等级时起作用。")
                    .comment("something else hands out higher levels. 0 = no cap.")
                    .comment("0 表示不限制。")
                    .push("effectLevelCap");

            goldenVowVictimMaxLevel = builder
                    .comment("Golden Vow, damage taken: -10% per level, so level 10 is full immunity.")
                    .comment("黄金树立誓（受击方）：每级减伤 10%，10 级即完全免伤。")
                    .comment("Default: 0")
                    .comment("默认值：0")
                    .defineInRange("goldenVowVictimMaxLevel", 0, 0, 255);

            goldenVowAttackerMaxLevel = builder
                    .comment("Golden Vow, damage dealt: +15% per level.")
                    .comment("黄金树立誓（攻击方）：每级增伤 15%。")
                    .comment("Default: 0")
                    .comment("默认值：0")
                    .defineInRange("goldenVowAttackerMaxLevel", 0, 0, 255);

            erdtreeProtectionMaxLevel = builder
                    .comment("Protection of the Erdtree: -20% per level against damage without a living attacker.")
                    .comment("黄金树庇护：对没有生物攻击者的伤害每级减伤 20%，5 级即完全免伤。")
                    .comment("Default: 0")
                    .comment("默认值：0")
                    .defineInRange("erdtreeProtectionMaxLevel", 0, 0, 255);

            incisionMaxLevel = builder
                    .comment("Incision: attack damage, attack speed and the armor penalty scale with level.")
                    .comment("切腹：攻击力、攻击速度加成和护甲、韧性削减随等级成倍放大。")
                    .comment("Default: 0")
                    .comment("默认值：0")
                    .defineInRange("incisionMaxLevel", 0, 0, 255);

            builder.pop();

            builder.push("incision");

            incisionLethalRetryInterval = builder
                    .comment("Incision: when its health drain reaches zero and the target survives the lethal hit, wait this many ticks before the next lethal hit. 1 = every tick.")
                    .comment("切腹：生命流尽时的致命一击未能致死的，间隔多少刻再结算下一次。填 1 为每刻结算。")
                    .comment("Default: 10")
                    .comment("默认值：10")
                    .defineInRange("lethalRetryInterval", 10, 1, 200);

            builder.pop();

            builder.push("burning");

            refreshBurning = builder
                    .comment("Burning from Destined Death, Blade of Death, Black Flame Blade, Unendurable Frenzy and Frenzied Burst.")
                    .comment("命定之死、死亡刀刃、黑焰刀刃、难耐癫火、划空癫火造成的燃烧。")
                    .comment("false: every hit adds another burn and all of them deal damage at the same time.")
                    .comment("false：每次命中各自附加一份燃烧，多份同时造成伤害。")
                    .comment("true: a new hit replaces the previous burn and restarts its duration. Counted separately per attacker and per enchantment.")
                    .comment("true：再次命中时以新的燃烧替换原有燃烧，并重新计时。不同攻击者、不同附魔分别计算。")
                    .comment("Default: false")
                    .comment("默认值：false")
                    .define("refreshInsteadOfStack", false);

            builder.pop();
        }
    }

    public static boolean enableDetailedLogging = false;

    public static String[] uninstallEnchantment = new String[0];

    // EnchantmentBase#isDisabled() 拿它判断自己缓存的禁用状态是不是过期了；0 表示配置还没加载过
    private static final AtomicInteger BAKE_GENERATION = new AtomicInteger();

    public static int rockBlasterMaxRange = 10;

    public static boolean rockBlasterSuppressCommonDrops = false;

    public static boolean rockBlasterDirectDigOnly = true;

    public static int prayerfulStrikeMaxHealth = 1000;

    public static boolean enableTrueDamage = true;

    public static boolean isTreasureVeryRaryEnchantment = false;

    public static boolean isTreasureRaryEnchantment = false;

    public static boolean isTreasureUncommonEnchantment = false;

    public static boolean levelLimit = false;

    public static double enchantingDifficulty = 1.0;

    // EnchantmentBase 的主构造在 super() 阶段只能传占位的 COMMON，不映射的话模组附魔全是权重 10，会把原版附魔挤出附魔台候选池。
    // 副作用是铁砧花费也读稀有度，Rare / Very Rare 档会变贵。
    public static boolean useVanillaRarityWeight = true;

    // 1.20.1 的 VillagerTrades.EnchantBookForEmeralds 从可交易附魔里等概率抽，不看权重；
    // 一百多个模组附魔进池会把经验修补这类原版附魔的概率压到原来的四分之一左右。
    public static boolean allowVillagerBookTrade = false;

    // 只管走中央事件处理器的附魔，自己用 @SubscribeEvent 监听的不受这个开关影响
    public static boolean allowMobTriggerEnchantments = true;

    // 覆盖全部 DEAD 分类和 RECOLLECT 里濒死触发的满月、死诞者、时间逆转，免得精英怪、Boss 拿到复活和范围反伤；
    // 只在 allowMobTriggerEnchantments 为 true 时才检查。
    public static boolean allowMobTriggerDeathEnchantments = false;

    // 只在服务端读：StealthHitboxSyncHelper 据此给隐身玩家挂屏蔽序列号，客户端只认序列号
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

        useVanillaRarityWeight = COMMON.useVanillaRarityWeight.get();
        allowVillagerBookTrade = COMMON.allowVillagerBookTrade.get();

        allowMobTriggerEnchantments = COMMON.allowMobTriggerEnchantments.get();
        allowMobTriggerDeathEnchantments = COMMON.allowMobTriggerDeathEnchantments.get();

        hideStealthHitbox = COMMON.hideStealthHitbox.get();

        goldenVowVictimMaxLevel = COMMON.goldenVowVictimMaxLevel.get();
        goldenVowAttackerMaxLevel = COMMON.goldenVowAttackerMaxLevel.get();
        erdtreeProtectionMaxLevel = COMMON.erdtreeProtectionMaxLevel.get();
        incisionMaxLevel = COMMON.incisionMaxLevel.get();
        incisionLethalRetryInterval = COMMON.incisionLethalRetryInterval.get();

        refreshBurning = COMMON.refreshBurning.get();

        // 静态字段全部换完再递增版本号：isDisabled() 读到新版本号时一定能看到新的 uninstallEnchantment
        BAKE_GENERATION.incrementAndGet();

        // 清掉各附魔缓存的禁用状态，uninstallEnchantment 改了之后 isDisabled() 才会重算
        EnchantmentBase.invalidateAllDisabledCaches();
    }

    public static int bakeGeneration() {
        return BAKE_GENERATION.get();
    }

    // 放宽比对：玩家常照着指令、NBT、语言文件或配置示例抄，带命名空间、引号、方括号、大小写不同，原样比对会悄悄不生效。
    // 附魔 id 只有小写字母、数字和下划线，放宽了也不会误伤；别的命名空间照样对不上。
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

    // Forge 的配置事件和 Fabric 上 Forge Config API Port 的回调都走这里
    public static void onLoaded() {
        bake();
    }

    private ConfigLoader() {
    }
}
