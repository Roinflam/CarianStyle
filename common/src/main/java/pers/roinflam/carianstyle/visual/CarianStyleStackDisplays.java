package pers.roinflam.carianstyle.visual;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.core.registries.BuiltInRegistries;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeManager;
import pers.roinflam.carianstyle.dynamicattr.dynamiceffect.DynamicAttributes;
import pers.roinflam.carianstyle.enchantment.EnchantmentCausalityPrinciple;
import pers.roinflam.carianstyle.enchantment.EnchantmentCorruptedWingSword;
import pers.roinflam.carianstyle.enchantment.EnchantmentGodskinSwaddling;
import pers.roinflam.carianstyle.enchantment.EnchantmentMillicentProsthesis;
import pers.roinflam.carianstyle.enchantment.EnchantmentSacredOrder;
import pers.roinflam.carianstyle.enchantment.combatskill.EnchantmentCorpsePiler;
import pers.roinflam.carianstyle.enchantment.combatskill.EnchantmentPatience;
import pers.roinflam.carianstyle.enchantment.combatskill.EnchantmentPrayerfulStrike;
import pers.roinflam.carianstyle.enchantment.combatskill.EnchantmentRepeatingThrust;
import pers.roinflam.carianstyle.enchantment.combatskill.EnchantmentUnsheathe;
import pers.roinflam.carianstyle.enchantment.dead.EnchantmentEpilepsySpread;
import pers.roinflam.carianstyle.enchantment.dead.EnchantmentScarletLonia;
import pers.roinflam.carianstyle.enchantment.recollect.EnchantmentBlood;
import pers.roinflam.carianstyle.enchantment.recollect.EnchantmentMikaelaBlade;
import pers.roinflam.carianstyle.utils.Reference;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// 进度条填充是 count / max，max 必须是这一项真实的封顶值，否则会提前撑满或者永远填不满。
// 门控：武器类要主手确实带着对应附魔，护甲类要任一护甲带着；龙徽大盾的层数自带时效，不另外门控。
// 读取器只在服务端主线程轮询时调用。
public final class CarianStyleStackDisplays {

    // 序列号两端共用，客户端按它反查显示元数据
    public static final int DRAGONCREST_GREATSHIELD = 1;
    public static final int MILLICENT_PROSTHESIS = 2;
    public static final int CORPSE_PILER = 3;
    public static final int CORRUPTED_WING_SWORD = 4;
    public static final int MIKAELA_BLADE = 5;
    public static final int UNSHEATHE = 6;
    public static final int PATIENCE = 7;
    public static final int SACRED_ORDER = 8;
    public static final int PRAYERFUL_STRIKE = 9;
    public static final int GODSKIN_SWADDLING = 10;
    public static final int BLOOD = 11;
    public static final int REPEATING_THRUST = 12;
    public static final int CAUSALITY_PRINCIPLE = 13;
    public static final int SCARLET_LONIA = 14;
    public static final int EPILEPSY_SPREAD = 15;
    public static final int FULL_MOON = 16;
    public static final int LIVING_CORPSE = 17;
    public static final int TIME_REVERSAL = 18;
    public static final int ANCIENT_DRAGON_LIGHTNING = 19;
    public static final int GREATBLADE_PHALANX = 20;
    public static final int BLOOD_RESONANCE = 21;
    public static final int MOON_RESONANCE = 22;

    private static final int DRAGONCREST_MAX = 20;
    private static final int CORPSE_PILER_MAX = 50;
    // 和附魔的 MAX_COMBO 一致。HUD 显示的是原始连击计数不是层数（每 4 次约一层、最多 5 层），所以上限是 20 不是 5
    private static final int CORRUPTED_WING_SWORD_MAX = 20;
    // 附魔里 amplifier 封顶 level*7-1，显示的 count = amplifier + 1，所以上限是等级 × 7
    private static final int MILLICENT_STACK_PER_LEVEL = 7;
    // 触发概率 = 1% + 计数 × 0.5%，计数到 198 时是 100%，下次攻击必出并清零，计数最多只到这里
    private static final int UNSHEATHE_MAX = 198;
    private static final float PATIENCE_MAX_RATIO = 0.4f;
    // 吸收盾是原版共享的，别的来源也算在里面，这里只是近似
    private static final int SACRED_ORDER_MAX_MULTIPLIER = 3;
    // 每 4 次攻击回一次血，计数在 0~3 之间转，到 3 就是下次回血
    private static final int GODSKIN_SWADDLING_MAX = 3;
    // 每 3 次攻击吸一次血，计数在 0~2 之间转
    private static final int BLOOD_MAX = 2;
    // 附魔有 1 秒触发冷却，冷却中计数会短暂超过 5，读取器用 Math.min 钳住显示值
    private static final int CAUSALITY_PRINCIPLE_MAX = 5;

    // 下面的时长照各附魔 setCooldown 抄的，只影响充能条比例，剩余秒数取自真实剩余刻
    // 冷却白天 3600、夜晚 1800，充能条表达不了会变的满值，固定取白天的；夜里触发时从半满开始
    private static final int FULL_MOON_COOLDOWN_TICKS = 3600;
    private static final int LIVING_CORPSE_COOLDOWN_TICKS = 4800;
    private static final int TIME_REVERSAL_COOLDOWN_TICKS = 6000;
    private static final int ANCIENT_DRAGON_LIGHTNING_COOLDOWN_TICKS = 1800;
    private static final int GREATBLADE_PHALANX_COOLDOWN_TICKS = 6000;

    // 下面的 key 要和各附魔里的常量一致，改一边另一边也要改
    private static final String CORPSE_PILER_KEY = "corpse_piler_kills";
    private static final String MIKAELA_BLADE_KEY = "mikaela_blade_combo";
    private static final String CORRUPTED_WING_SWORD_KEY = "corrupted_wing_sword_combo";
    private static final String UNSHEATHE_KEY = "unsheathe_attack_count";
    private static final String PATIENCE_KEY = "patience_accumulated";
    private static final String GODSKIN_SWADDLING_KEY = "godskin_swaddling_attack";
    private static final String BLOOD_KEY = "blood_attack_count";
    private static final String REPEATING_THRUST_KEY = "repeating_thrust_stacks";
    private static final String CAUSALITY_PRINCIPLE_KEY = "causality_principle";

    private static final String SCARLET_LONIA_COOLDOWN_KEY = "scarlet_lonia_cooldown";
    private static final String EPILEPSY_SPREAD_COOLDOWN_KEY = "epilepsy_spread_cooldown";
    private static final int DEAD_COOLDOWN_TICKS = 1800;

    // 满月、死诞者、回溯的 key 带 _cooldown 后缀，古龙雷电、巨剑方阵没有，直接用附魔 id
    private static final String FULL_MOON_COOLDOWN_KEY = "full_moon_cooldown";
    private static final String LIVING_CORPSE_COOLDOWN_KEY = "living_corpse_cooldown";
    private static final String TIME_REVERSAL_COOLDOWN_KEY = "time_reversal_cooldown";
    private static final String ANCIENT_DRAGON_LIGHTNING_COOLDOWN_KEY = "ancient_dragon_lightning";
    private static final String GREATBLADE_PHALANX_COOLDOWN_KEY = "greatblade_phalanx";

    private static final String FULL_MOON_ID = "full_moon";
    private static final String BLOOD_ID = "blood";
    private static final String BLOOD_SLASH_ID = "blood_slash";
    private static final String BLOOD_COLLECTION_ID = "blood_collection";
    private static final String DARK_MOON_ID = "dark_moon";

    private static final String BLOOD_RESONANCE_NAME_KEY = "carianstyle.hud.blood_resonance";
    private static final String MOON_RESONANCE_NAME_KEY = "carianstyle.hud.moon_resonance";
    private static final int BLOOD_RESONANCE_COLOR = 0xB01030;
    private static final int MOON_RESONANCE_COLOR = 0x7E9CFF;

    // 要和 EnchantmentPrayerfulStrike.MAX_HEALTH_MODIFIER_ID 一致，按这个 UUID 反查已累积的永久生命上限
    private static final UUID PRAYERFUL_STRIKE_MAX_HEALTH_MODIFIER_ID =
            UUID.fromString("b55a7c8a-df03-bca7-b5ea-ec703b261525");

    // 只缓存非 null：注册表还没就绪时查到的 null 不能固化下来。
    // 读取器只在服务端主线程调，但解析可能在别的时机触发，所以用 ConcurrentHashMap。
    private static final Map<String, Enchantment> ENCHANTMENT_ID_CACHE = new ConcurrentHashMap<>();

    private static boolean initialized = false;

    private CarianStyleStackDisplays() {
    }

    public static void init() {
        if (initialized) {
            return;
        }
        initialized = true;

        StackDisplayRegistry.register(
                DRAGONCREST_GREATSHIELD,
                new StackDisplayRegistry.Info("enchantment.carianstyle.dragoncrest_greatshield", 0x5AA0FF),
                (player, ctx) -> {
                    int amp = DynamicAttributeManager.getAmplifier(player, DynamicAttributes.DRAGONCREST_GREATSHIELD);
                    if (amp < 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(amp + 1, DRAGONCREST_MAX);
                });

        StackDisplayRegistry.register(
                CORPSE_PILER,
                new StackDisplayRegistry.Info("enchantment.carianstyle.corpse_piler", 0xD64550),
                (player, ctx) -> {
                    if (!mainHandHas(ctx, EnchantmentCorpsePiler.class)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int count = EnchantmentDataManager.getCounter(CORPSE_PILER_KEY, player.getUUID());
                    return new StackDisplayRegistry.Stacks(count, CORPSE_PILER_MAX);
                });

        StackDisplayRegistry.register(
                CORRUPTED_WING_SWORD,
                new StackDisplayRegistry.Info("enchantment.carianstyle.corrupted_wing_sword", 0xB05CE0),
                (player, ctx) -> {
                    if (!mainHandHas(ctx, EnchantmentCorruptedWingSword.class)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int count = EnchantmentDataManager.getCounter(CORRUPTED_WING_SWORD_KEY, player.getUUID());
                    return new StackDisplayRegistry.Stacks(count, CORRUPTED_WING_SWORD_MAX);
                });

        StackDisplayRegistry.register(
                MIKAELA_BLADE,
                new StackDisplayRegistry.Info("enchantment.carianstyle.mikaela_blade", 0x5FE0C8),
                (player, ctx) -> {
                    if (!mainHandHas(ctx, EnchantmentMikaelaBlade.class)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int count = EnchantmentDataManager.getCounter(MIKAELA_BLADE_KEY, player.getUUID());
                    return new StackDisplayRegistry.Stacks(count, 0);
                });

        // 层数存在共享的 ATTACK_BOOST amplifier 里，先确认主手带着米莉森才显示，免得把别的攻击增益算进来。
        // 满层后附魔会把 amplifier 刷到翻倍档，count 超过上限，进度条直接撑满。
        StackDisplayRegistry.register(
                MILLICENT_PROSTHESIS,
                new StackDisplayRegistry.Info("enchantment.carianstyle.millicent_prosthesis", 0xF2B135),
                (player, ctx) -> {
                    int level = mainHandLevel(ctx, EnchantmentMillicentProsthesis.class);
                    if (level <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int amp = DynamicAttributeManager.getAmplifier(player, DynamicAttributes.ATTACK_BOOST);
                    if (amp < 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int max = level * MILLICENT_STACK_PER_LEVEL;
                    return new StackDisplayRegistry.Stacks(amp + 1, max);
                });

        StackDisplayRegistry.register(
                UNSHEATHE,
                new StackDisplayRegistry.Info("enchantment.carianstyle.unsheathe", 0x88B5CC),
                (player, ctx) -> {
                    if (!mainHandHas(ctx, EnchantmentUnsheathe.class)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int count = EnchantmentDataManager.getCounter(UNSHEATHE_KEY, player.getUUID());
                    return new StackDisplayRegistry.Stacks(count, UNSHEATHE_MAX);
                });

        StackDisplayRegistry.register(
                PATIENCE,
                new StackDisplayRegistry.Info("enchantment.carianstyle.patience", 0xC07BB0),
                (player, ctx) -> {
                    int level = mainHandLevel(ctx, EnchantmentPatience.class);
                    if (level <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    Float accumulated = EnchantmentDataManager.getData(PATIENCE_KEY, player.getUUID());
                    if (accumulated == null || accumulated <= 0f) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int max = Math.max(1, (int) (player.getMaxHealth() * level * PATIENCE_MAX_RATIO));
                    return new StackDisplayRegistry.Stacks(Math.round(accumulated), max);
                });

        StackDisplayRegistry.register(
                SACRED_ORDER,
                new StackDisplayRegistry.Info("enchantment.carianstyle.sacred_order", 0xE0C060),
                (player, ctx) -> {
                    if (!armorHas(ctx, EnchantmentSacredOrder.class)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    float absorption = player.getAbsorptionAmount();
                    if (absorption <= 0f) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int max = Math.max(1, (int) (player.getMaxHealth() * SACRED_ORDER_MAX_MULTIPLIER));
                    return new StackDisplayRegistry.Stacks(Math.round(absorption), max);
                });

        StackDisplayRegistry.register(
                PRAYERFUL_STRIKE,
                new StackDisplayRegistry.Info("enchantment.carianstyle.prayerful_strike", 0x86C06E),
                (player, ctx) -> {
                    if (!mainHandHas(ctx, EnchantmentPrayerfulStrike.class)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    AttributeInstance attribute = player.getAttribute(Attributes.MAX_HEALTH);
                    if (attribute == null) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    AttributeModifier modifier = attribute.getModifier(PRAYERFUL_STRIKE_MAX_HEALTH_MODIFIER_ID);
                    if (modifier == null || modifier.getAmount() <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int max = Math.max(1, (int) ConfigLoader.prayerfulStrikeMaxHealth);
                    return new StackDisplayRegistry.Stacks((int) Math.round(modifier.getAmount()), max);
                });

        StackDisplayRegistry.register(
                GODSKIN_SWADDLING,
                new StackDisplayRegistry.Info("enchantment.carianstyle.godskin_swaddling", 0xCBB892),
                (player, ctx) -> {
                    if (!mainHandHas(ctx, EnchantmentGodskinSwaddling.class)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int count = EnchantmentDataManager.getCounter(GODSKIN_SWADDLING_KEY, player.getUUID());
                    return new StackDisplayRegistry.Stacks(count, GODSKIN_SWADDLING_MAX);
                });

        StackDisplayRegistry.register(
                BLOOD,
                new StackDisplayRegistry.Info("enchantment.carianstyle.blood", 0x8E2F4A),
                (player, ctx) -> {
                    if (!mainHandHas(ctx, EnchantmentBlood.class)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int count = EnchantmentDataManager.getCounter(BLOOD_KEY, player.getUUID());
                    return new StackDisplayRegistry.Stacks(count, BLOOD_MAX);
                });

        StackDisplayRegistry.register(
                REPEATING_THRUST,
                new StackDisplayRegistry.Info("enchantment.carianstyle.repeating_thrust", 0xE07A50),
                (player, ctx) -> {
                    if (!mainHandHas(ctx, EnchantmentRepeatingThrust.class)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int count = EnchantmentDataManager.getCounter(REPEATING_THRUST_KEY, player.getUUID());
                    return new StackDisplayRegistry.Stacks(count, 0);
                });

        StackDisplayRegistry.register(
                CAUSALITY_PRINCIPLE,
                new StackDisplayRegistry.Info("enchantment.carianstyle.causality_principle", 0x7268C0),
                (player, ctx) -> {
                    if (!armorHas(ctx, EnchantmentCausalityPrinciple.class)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int count = EnchantmentDataManager.getCounter(CAUSALITY_PRINCIPLE_KEY, player.getUUID());
                    return new StackDisplayRegistry.Stacks(Math.min(count, CAUSALITY_PRINCIPLE_MAX), CAUSALITY_PRINCIPLE_MAX);
                });

        StackDisplayRegistry.register(
                SCARLET_LONIA,
                new StackDisplayRegistry.Info("enchantment.carianstyle.scarlet_lonia", 0xE0244A),
                (player, ctx) -> {
                    if (!armorHas(ctx, EnchantmentScarletLonia.class)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int remaining = EnchantmentDataManager.getRemainingCooldown(SCARLET_LONIA_COOLDOWN_KEY, player.getUUID());
                    if (remaining <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(remaining, DEAD_COOLDOWN_TICKS, true);
                });

        StackDisplayRegistry.register(
                EPILEPSY_SPREAD,
                new StackDisplayRegistry.Info("enchantment.carianstyle.epilepsy_spread", 0xFF6A1A),
                (player, ctx) -> {
                    if (!armorHas(ctx, EnchantmentEpilepsySpread.class)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int remaining = EnchantmentDataManager.getRemainingCooldown(EPILEPSY_SPREAD_COOLDOWN_KEY, player.getUUID());
                    if (remaining <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(remaining, DEAD_COOLDOWN_TICKS, true);
                });

        StackDisplayRegistry.register(
                FULL_MOON,
                new StackDisplayRegistry.Info("enchantment.carianstyle.full_moon", 0xC9D8FF),
                (player, ctx) -> {
                    if (!anyArmorHasEnchId(ctx, FULL_MOON_ID)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int remaining = EnchantmentDataManager.getRemainingCooldown(FULL_MOON_COOLDOWN_KEY, player.getUUID());
                    if (remaining <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(remaining, FULL_MOON_COOLDOWN_TICKS, true);
                });

        StackDisplayRegistry.register(
                LIVING_CORPSE,
                new StackDisplayRegistry.Info("enchantment.carianstyle.living_corpse", 0x84B58A),
                (player, ctx) -> {
                    if (!anyArmorHasEnchId(ctx, "living_corpse")) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int remaining = EnchantmentDataManager.getRemainingCooldown(LIVING_CORPSE_COOLDOWN_KEY, player.getUUID());
                    if (remaining <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(remaining, LIVING_CORPSE_COOLDOWN_TICKS, true);
                });

        StackDisplayRegistry.register(
                TIME_REVERSAL,
                new StackDisplayRegistry.Info("enchantment.carianstyle.time_reversal", 0xB8902A),
                (player, ctx) -> {
                    if (!anyArmorHasEnchId(ctx, "time_reversal")) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int remaining = EnchantmentDataManager.getRemainingCooldown(TIME_REVERSAL_COOLDOWN_KEY, player.getUUID());
                    if (remaining <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(remaining, TIME_REVERSAL_COOLDOWN_TICKS, true);
                });

        StackDisplayRegistry.register(
                ANCIENT_DRAGON_LIGHTNING,
                new StackDisplayRegistry.Info("enchantment.carianstyle.ancient_dragon_lightning", 0xC41E1E),
                (player, ctx) -> {
                    if (!anyArmorHasEnchId(ctx, "ancient_dragon_lightning")) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int remaining = EnchantmentDataManager.getRemainingCooldown(ANCIENT_DRAGON_LIGHTNING_COOLDOWN_KEY, player.getUUID());
                    if (remaining <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(remaining, ANCIENT_DRAGON_LIGHTNING_COOLDOWN_TICKS, true);
                });

        StackDisplayRegistry.register(
                GREATBLADE_PHALANX,
                new StackDisplayRegistry.Info("enchantment.carianstyle.greatblade_phalanx", 0x9D8AFF),
                (player, ctx) -> {
                    if (!anyArmorHasEnchId(ctx, "greatblade_phalanx")) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int remaining = EnchantmentDataManager.getRemainingCooldown(GREATBLADE_PHALANX_COOLDOWN_KEY, player.getUUID());
                    if (remaining <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(remaining, GREATBLADE_PHALANX_COOLDOWN_TICKS, true);
                });

        StackDisplayRegistry.register(
                BLOOD_RESONANCE,
                new StackDisplayRegistry.Info(BLOOD_RESONANCE_NAME_KEY, BLOOD_RESONANCE_COLOR),
                (player, ctx) -> {
                    boolean active = mainHandEnchLevelById(ctx, BLOOD_ID) > 0
                            && mainHandEnchLevelById(ctx, BLOOD_SLASH_ID) > 0
                            && mainHandEnchLevelById(ctx, BLOOD_COLLECTION_ID) > 0;
                    if (!active) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(1, 0);
                });

        StackDisplayRegistry.register(
                MOON_RESONANCE,
                new StackDisplayRegistry.Info(MOON_RESONANCE_NAME_KEY, MOON_RESONANCE_COLOR),
                (player, ctx) -> {
                    boolean active = mainHandEnchLevelById(ctx, DARK_MOON_ID) > 0
                            && anyArmorHasEnchId(ctx, FULL_MOON_ID);
                    if (!active) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(1, 0);
                });
    }

    private static boolean mainHandHas(@Nonnull EquipmentEnchantContext ctx,
                                       @Nonnull Class<? extends EnchantmentBase> clazz) {
        return mainHandLevel(ctx, clazz) > 0;
    }

    private static int mainHandLevel(@Nonnull EquipmentEnchantContext ctx,
                                     @Nonnull Class<? extends EnchantmentBase> clazz) {
        return ctx.mainHandLevel(EnchantmentRegistry.getEnchantmentByClass(clazz));
    }

    private static boolean armorHas(@Nonnull EquipmentEnchantContext ctx,
                                    @Nonnull Class<? extends EnchantmentBase> clazz) {
        return ctx.armorMaxLevel(EnchantmentRegistry.getEnchantmentByClass(clazz)) > 0;
    }

    @Nullable
    private static Enchantment resolveEnchantment(@Nonnull String enchId) {
        Enchantment cached = ENCHANTMENT_ID_CACHE.get(enchId);
        if (cached != null) {
            return cached;
        }
        Enchantment resolved = BuiltInRegistries.ENCHANTMENT.get(new ResourceLocation(Reference.MOD_ID, enchId));
        if (resolved != null) {
            ENCHANTMENT_ID_CACHE.put(enchId, resolved);
        }
        return resolved;
    }

    private static int mainHandEnchLevelById(@Nonnull EquipmentEnchantContext ctx, @Nonnull String enchId) {
        return ctx.mainHandLevel(resolveEnchantment(enchId));
    }

    private static boolean anyArmorHasEnchId(@Nonnull EquipmentEnchantContext ctx, @Nonnull String enchId) {
        return ctx.armorMaxLevel(resolveEnchantment(enchId)) > 0;
    }
}
