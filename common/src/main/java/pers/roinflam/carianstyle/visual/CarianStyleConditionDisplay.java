package pers.roinflam.carianstyle.visual;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import net.minecraft.core.registries.BuiltInRegistries;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeManager;
import pers.roinflam.carianstyle.dynamicattr.dynamiceffect.DynamicAttributes;
import pers.roinflam.carianstyle.enchantment.EnchantmentBlackFlameShelter;
import pers.roinflam.carianstyle.enchantment.EnchantmentConcealingVeil;
import pers.roinflam.carianstyle.enchantment.EnchantmentEatShit;
import pers.roinflam.carianstyle.utils.Reference;
import pers.roinflam.carianstyle.utils.util.DayNightUtil;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// 序列号占 32~39，新加的从 40 起。
// 黑焰庇护、快步、诺克斯之月按四件护甲等级之和算，要用 armorSumLevel，armorMaxLevel 会显示得远小于实际。
// 只有隐匿面纱画进度条，其余要么条件一直成立，要么拿不到总量（吃屎的时长取决于攻击者等级）。
// 剑舞、熔炉之羽有原版攻击力度条和药水图标，卡利亚方阵的状态锁在 SynchronizationTask 里查不到，先祖之魂 / 先祖之角效果恒定，都不做。
public final class CarianStyleConditionDisplay {

    public static final int BLACK_FLAME_SHELTER = 32;
    public static final int CONCEALING_VEIL_BATTLE = 33;
    public static final int EAT_SHIT_DEBUFF = 34;
    public static final int QUICKSTEP = 35;
    public static final int CRAGBLADE = 36;
    public static final int MOON_OF_NOXTURA = 37;
    public static final int DARK_ABANDONED_CHILD = 38;
    // StackHudOverlay.isBadgeRow 按这个号把它画成徽标，改号要一起改
    public static final int STEALTH_ACTIVE = 39;

    private static final String BLACK_FLAME_SHELTER_ID = "black_flame_shelter";
    private static final String CONCEALING_VEIL_ID = "concealing_veil";
    private static final String QUICKSTEP_ID = "quickstep";
    private static final String CRAGBLADE_ID = "cragblade";
    private static final String MOON_OF_NOXTURA_ID = "moon_of_noxtura";
    private static final String DARK_ABANDONED_CHILD_ID = "dark_abandoned_child";

    private static final String BLACK_FLAME_SHELTER_NAME_KEY = "enchantment.carianstyle.black_flame_shelter";
    private static final String CONCEALING_VEIL_NAME_KEY = "enchantment.carianstyle.concealing_veil";
    private static final String QUICKSTEP_NAME_KEY = "enchantment.carianstyle.quickstep";
    private static final String CRAGBLADE_NAME_KEY = "enchantment.carianstyle.cragblade";
    private static final String MOON_OF_NOXTURA_NAME_KEY = "enchantment.carianstyle.moon_of_noxtura";
    private static final String DARK_ABANDONED_CHILD_NAME_KEY = "enchantment.carianstyle.dark_abandoned_child";
    // 不用附魔自己的名称键：这行显示在中招者身上，他手里未必有这个附魔
    private static final String EAT_SHIT_NAME_KEY = "carianstyle.hud.eat_shit_debuff";
    // 不绑具体附魔：暗杀办法、无形刀刃、隐匿面纱都会给 STEALTH
    private static final String STEALTH_NAME_KEY = "carianstyle.hud.stealth_active";

    private static final int BLACK_FLAME_SHELTER_COLOR = 0x5A3A7A;
    private static final int CONCEALING_VEIL_COLOR = 0x6A7A96;
    private static final int EAT_SHIT_COLOR = 0x8A7A2A;
    private static final int QUICKSTEP_COLOR = 0x4AC0B0;
    private static final int CRAGBLADE_COLOR = 0x9A8468;
    private static final int MOON_OF_NOXTURA_COLOR = 0x4A5AA0;
    private static final int DARK_ABANDONED_CHILD_COLOR = 0x6A4A8A;
    private static final int STEALTH_COLOR = 0x8AA0A8;

    // 下面的数照各附魔实现里的倍率抄的，那边改了这里要跟着改

    // 存千分比，每级 12.5% 用整数百分比存不下
    private static final int BLACK_FLAME_SHELTER_PERMILLE_PER_LEVEL = 125;

    // 要和两个附魔里的 Math.min(totalLevel, 10) 一致，只在 levelLimit 开着时钳
    private static final int ARMOR_TOTAL_LEVEL_CAP = 10;

    // 直接引用附魔的常量，不抄字面量。7 级上限是防减伤系数到 0（8 级）甚至变负（9 级起挨打变回血）的，
    // 和能关掉的 ARMOR_TOTAL_LEVEL_CAP 不是一回事，所以无条件钳；HUD 不跟着钳会显示减伤 150%。
    private static final int BLACK_FLAME_SHELTER_MAX_LEVEL =
            EnchantmentBlackFlameShelter.MAX_EFFECTIVE_LEVEL;

    // 不能在类初始化时抄成常量：时长可配，客户端本地的配置未必和服务端一样。
    // 每次读句柄，值由服务端在登录时下发（ValueSyncHandler）。
    private static int concealingVeilTotalTicks() {
        return EnchantmentConcealingVeil.BATTLE_DURATION.getInt();
    }

    private static final int QUICKSTEP_HEALTH_STEP_PERCENT = 5;

    private static final int DARK_ABANDONED_CHILD_PERCENT = 10;

    // 只缓存非 null：注册表还没就绪时查到的 null 不能固化下来
    private static final Map<String, Enchantment> ENCHANTMENT_ID_CACHE = new ConcurrentHashMap<>();

    // 重复 register 会抛 IllegalArgumentException，打断整个 setup
    private static boolean initialized = false;

    private CarianStyleConditionDisplay() {
    }

    // 要在主线程上调：StackDisplayRegistry 里是普通集合，不能并发写
    public static void register() {
        if (initialized) {
            return;
        }
        initialized = true;

        StackDisplayRegistry.register(
                BLACK_FLAME_SHELTER,
                new StackDisplayRegistry.Info(BLACK_FLAME_SHELTER_NAME_KEY, BLACK_FLAME_SHELTER_COLOR),
                (player, ctx) -> {
                    int total = armorSumLevelById(ctx, BLACK_FLAME_SHELTER_ID);
                    total = EnchantmentBase.applyLevelLimit(resolveEnchantment(BLACK_FLAME_SHELTER_ID), total, ARMOR_TOTAL_LEVEL_CAP);
                    total = Math.min(total, BLACK_FLAME_SHELTER_MAX_LEVEL);
                    if (total <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int percent = total * BLACK_FLAME_SHELTER_PERMILLE_PER_LEVEL / 10;
                    return new StackDisplayRegistry.Stacks(percent, 0);
                });

        // 门控用 armorMaxLevel：隐匿面纱只看带没带，不看几级
        StackDisplayRegistry.register(
                CONCEALING_VEIL_BATTLE,
                new StackDisplayRegistry.Info(CONCEALING_VEIL_NAME_KEY, CONCEALING_VEIL_COLOR),
                (player, ctx) -> {
                    if (armorMaxLevelById(ctx, CONCEALING_VEIL_ID) <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int remaining = EnchantmentDataManager.getRemainingCooldown(
                            EnchantmentConcealingVeil.BATTLE_COOLDOWN_KEY, player.getUUID());
                    if (remaining <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(
                            remaining, concealingVeilTotalTicks(), true);
                });

        // 不按装备门控：中招者手里未必有这个附魔。
        // max 传 0：总时长是攻击者等级 × 80，受击方拿不到攻击者的等级。
        StackDisplayRegistry.register(
                EAT_SHIT_DEBUFF,
                new StackDisplayRegistry.Info(EAT_SHIT_NAME_KEY, EAT_SHIT_COLOR),
                (player, ctx) -> {
                    int remaining = EnchantmentDataManager.getRemainingCooldown(
                            EnchantmentEatShit.DEBUFF_KEY, player.getUUID());
                    if (remaining <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(remaining, 0, true);
                });

        // 附魔没套 levelLimit，这里也不钳；显示的是速度效果的等级，不是百分比
        StackDisplayRegistry.register(
                QUICKSTEP,
                new StackDisplayRegistry.Info(QUICKSTEP_NAME_KEY, QUICKSTEP_COLOR),
                (player, ctx) -> {
                    int total = armorSumLevelById(ctx, QUICKSTEP_ID);
                    if (total <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    float maxHealth = player.getMaxHealth();
                    if (maxHealth <= 0f) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    float missingPercent = 1f - player.getHealth() / maxHealth;
                    int speedLevel = (int) (missingPercent * 100 / QUICKSTEP_HEALTH_STEP_PERCENT * total);
                    if (speedLevel <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(speedLevel, 0);
                });

        // 查动态属性不查主手：换了武器窗口照样有效。
        // 显示附魔等级不显示剩余时间：DynamicAttributeInstance.getDuration 在包外不保证可见。
        StackDisplayRegistry.register(
                CRAGBLADE,
                new StackDisplayRegistry.Info(CRAGBLADE_NAME_KEY, CRAGBLADE_COLOR),
                (player, ctx) -> {
                    int amplifier = DynamicAttributeManager.getAmplifier(player, DynamicAttributes.CRAGBLADE);
                    if (amplifier < 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(amplifier + 1, 0);
                });

        StackDisplayRegistry.register(
                MOON_OF_NOXTURA,
                new StackDisplayRegistry.Info(MOON_OF_NOXTURA_NAME_KEY, MOON_OF_NOXTURA_COLOR),
                (player, ctx) -> {
                    if (isDay(player)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int total = armorSumLevelById(ctx, MOON_OF_NOXTURA_ID);
                    total = EnchantmentBase.applyLevelLimit(resolveEnchantment(MOON_OF_NOXTURA_ID), total, ARMOR_TOTAL_LEVEL_CAP);
                    if (total <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(total, 0);
                });

        StackDisplayRegistry.register(
                DARK_ABANDONED_CHILD,
                new StackDisplayRegistry.Info(DARK_ABANDONED_CHILD_NAME_KEY, DARK_ABANDONED_CHILD_COLOR),
                (player, ctx) -> {
                    if (isDay(player)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    if (mainHandLevelById(ctx, DARK_ABANDONED_CHILD_ID) <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(DARK_ABANDONED_CHILD_PERCENT, 0);
                });

        StackDisplayRegistry.register(
                STEALTH_ACTIVE,
                new StackDisplayRegistry.Info(STEALTH_NAME_KEY, STEALTH_COLOR),
                (player, ctx) -> {
                    if (!DynamicAttributeManager.has(player, DynamicAttributes.STEALTH)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(1, 0);
                });
    }

    // 客户端 isDay() 恒为白天，所以走 DayNightUtil；服务端口径同诺克斯之月、暗弃子的 level().isDay()
    private static boolean isDay(@Nonnull Player player) {
        return DayNightUtil.isDay(player.level());
    }

    private static int mainHandLevelById(@Nonnull EquipmentEnchantContext ctx, @Nonnull String enchId) {
        return ctx.mainHandLevel(resolveEnchantment(enchId));
    }

    private static int armorMaxLevelById(@Nonnull EquipmentEnchantContext ctx, @Nonnull String enchId) {
        return ctx.armorMaxLevel(resolveEnchantment(enchId));
    }

    // 没钳等级上限，调用方按对应附魔的 levelLimit 口径自己钳
    private static int armorSumLevelById(@Nonnull EquipmentEnchantContext ctx, @Nonnull String enchId) {
        return ctx.armorSumLevel(resolveEnchantment(enchId));
    }

    @Nullable
    private static Enchantment resolveEnchantment(@Nonnull String enchId) {
        Enchantment cached = ENCHANTMENT_ID_CACHE.get(enchId);
        if (cached != null) {
            return cached;
        }
        Enchantment resolved = BuiltInRegistries.ENCHANTMENT.get(
                new ResourceLocation(Reference.MOD_ID, enchId));
        if (resolved != null) {
            ENCHANTMENT_ID_CACHE.put(enchId, resolved);
        }
        return resolved;
    }
}
