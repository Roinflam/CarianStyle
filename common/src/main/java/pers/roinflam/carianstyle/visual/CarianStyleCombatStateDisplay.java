package pers.roinflam.carianstyle.visual;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import pers.roinflam.carianstyle.event.PlayerEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import pers.roinflam.carianstyle.enchantment.recollect.EnchantmentWarrior;
import pers.roinflam.carianstyle.utils.Reference;
import pers.roinflam.carianstyle.utils.helper.dot.DamageOverTimeManager;
import pers.roinflam.carianstyle.utils.util.EntityUtil;
import pers.roinflam.carianstyle.utils.util.DayNightUtil;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// 序列号占 25~31，1~24 已被别的显示类占了。除誓复仇外都传 max = 0：
// 这些条件大部分时间一直成立，配进度条会常年满格、一直在闪。
public final class CarianStyleCombatStateDisplay {

    public static final int VOWED_REVENGE = 25;
    public static final int WARRIOR_BLEED = 26;
    public static final int BROKEN_STAR_OFFENSE = 27;
    public static final int BROKEN_STAR_DEFENSE = 28;
    public static final int OFFER_SWORD = 29;
    public static final int RED_FEATHERED = 30;
    public static final int BLUE_FEATHERED = 31;

    private static final String VOWED_REVENGE_ID = "vowed_revenge";
    private static final String WARRIOR_ID = "warrior";
    private static final String BROKEN_STAR_ID = "broken_star";
    private static final String OFFER_SWORD_ID = "offer_sword";
    private static final String RED_FEATHERED_ID = "red_feathered_branchsword";
    private static final String BLUE_FEATHERED_ID = "blue_feathered_branchsword";

    private static final String VOWED_REVENGE_NAME_KEY = "enchantment.carianstyle.vowed_revenge";
    private static final String WARRIOR_NAME_KEY = "enchantment.carianstyle.warrior";
    private static final String OFFER_SWORD_NAME_KEY = "enchantment.carianstyle.offer_sword";
    private static final String RED_FEATHERED_NAME_KEY = "enchantment.carianstyle.red_feathered_branchsword";
    private static final String BLUE_FEATHERED_NAME_KEY = "enchantment.carianstyle.blue_feathered_branchsword";
    // 碎星拆成攻守两行：两档互斥，共用一行的话数字分不清是增伤还是减伤
    private static final String BROKEN_STAR_OFFENSE_NAME_KEY = "carianstyle.hud.broken_star_offense";
    private static final String BROKEN_STAR_DEFENSE_NAME_KEY = "carianstyle.hud.broken_star_defense";

    private static final int VOWED_REVENGE_COLOR = 0x8A1420;
    private static final int WARRIOR_COLOR = 0x8A1018;
    private static final int BROKEN_STAR_OFFENSE_COLOR = 0x6A8AE0;
    private static final int BROKEN_STAR_DEFENSE_COLOR = 0x7A4AC0;
    private static final int OFFER_SWORD_COLOR = 0xFFD87A;
    private static final int RED_FEATHERED_COLOR = 0xE04A4A;
    private static final int BLUE_FEATHERED_COLOR = 0x4A9AE0;

    // 下面的数照各附魔实现里的倍率抄的，那边改了这里要跟着改

    // 要和 EnchantmentVowedRevenge.MAX_COUNTED_TARGETS 一致，那边超过这个数就不再增伤了
    private static final int VOWED_REVENGE_MAX = 20;
    // 要和 EnchantmentVowedRevenge.MAX_SEARCH_RADIUS 一致
    private static final int VOWED_REVENGE_MAX_RADIUS = 8;

    private static final int BROKEN_STAR_OFFENSE_DAY = 50;
    private static final int BROKEN_STAR_OFFENSE_NIGHT = 100;
    private static final int BROKEN_STAR_DEFENSE_DAY = 25;
    private static final int BROKEN_STAR_DEFENSE_NIGHT = 50;

    private static final int OFFER_SWORD_PERCENT_PER_LEVEL = 10;
    private static final int RED_FEATHERED_PERCENT_PER_LEVEL = 20;
    private static final int BLUE_FEATHERED_PERCENT_PER_LEVEL = 10;
    // 要和 EnchantmentBlueFeatheredBranchsword.MAX_EFFECTIVE_LEVEL 一致，不封顶的话高等级武器会显示一个达不到的减伤
    private static final int BLUE_FEATHERED_MAX_LEVEL = 9;

    private static final float FEATHERED_HEALTH_THRESHOLD = 0.2f;

    private static final int VOWED_REVENGE_CACHE_TICKS = 10;

    // 只缓存非 null：注册表还没就绪时查到的 null 不能固化下来
    private static final Map<String, Enchantment> ENCHANTMENT_ID_CACHE = new ConcurrentHashMap<>();

    // 只在服务端主线程读写，所以用普通 HashMap；登出时由 CacheCleanup 清掉
    private static final Map<UUID, NearbyCount> NEARBY_CACHE = new HashMap<>();

    // 重复 register 会抛 IllegalArgumentException，打断整个 setup
    private static boolean initialized = false;

    private CarianStyleCombatStateDisplay() {
    }

    private record NearbyCount(long gameTime, int count) {
    }

    // 要在主线程上调：StackDisplayRegistry 里是普通集合，不能并发写
    public static void register() {
        if (initialized) {
            return;
        }
        initialized = true;

        StackDisplayRegistry.register(
                VOWED_REVENGE,
                new StackDisplayRegistry.Info(VOWED_REVENGE_NAME_KEY, VOWED_REVENGE_COLOR),
                (player, ctx) -> {
                    int level = mainHandLevelById(ctx, VOWED_REVENGE_ID);
                    if (level <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int radius = Math.min(level * 2, VOWED_REVENGE_MAX_RADIUS);
                    int count = countNearby(player, radius);
                    if (count <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(count, VOWED_REVENGE_MAX);
                });

        StackDisplayRegistry.register(
                WARRIOR_BLEED,
                new StackDisplayRegistry.Info(WARRIOR_NAME_KEY, WARRIOR_COLOR),
                (player, ctx) -> {
                    if (mainHandLevelById(ctx, WARRIOR_ID) <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    float remaining = DamageOverTimeManager.getRemainingDamage(player, EnchantmentWarrior.DOT_TAG);
                    if (remaining <= 0f) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    // 向上取整，不然最后半秒还在掉血 HUD 却显示 0
                    int display = (int) Math.ceil(remaining);
                    return new StackDisplayRegistry.Stacks(display, 0);
                });

        // 半血算攻势（>=，同附魔），守势是严格小于，两档不重叠也没空档
        StackDisplayRegistry.register(
                BROKEN_STAR_OFFENSE,
                new StackDisplayRegistry.Info(BROKEN_STAR_OFFENSE_NAME_KEY, BROKEN_STAR_OFFENSE_COLOR),
                (player, ctx) -> {
                    if (mainHandLevelById(ctx, BROKEN_STAR_ID) <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    if (player.getHealth() < player.getMaxHealth() / 2) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int percent = isNight(player) ? BROKEN_STAR_OFFENSE_NIGHT : BROKEN_STAR_OFFENSE_DAY;
                    return new StackDisplayRegistry.Stacks(percent, 0);
                });

        StackDisplayRegistry.register(
                BROKEN_STAR_DEFENSE,
                new StackDisplayRegistry.Info(BROKEN_STAR_DEFENSE_NAME_KEY, BROKEN_STAR_DEFENSE_COLOR),
                (player, ctx) -> {
                    if (mainHandLevelById(ctx, BROKEN_STAR_ID) <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    if (player.getHealth() >= player.getMaxHealth() / 2) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int percent = isNight(player) ? BROKEN_STAR_DEFENSE_NIGHT : BROKEN_STAR_DEFENSE_DAY;
                    return new StackDisplayRegistry.Stacks(percent, 0);
                });

        // 奉剑在附魔里没套 levelLimit，这里也用原始等级
        StackDisplayRegistry.register(
                OFFER_SWORD,
                new StackDisplayRegistry.Info(OFFER_SWORD_NAME_KEY, OFFER_SWORD_COLOR),
                (player, ctx) -> {
                    int level = mainHandLevelById(ctx, OFFER_SWORD_ID);
                    if (level <= 0) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    if (player.getHealth() < player.getMaxHealth()) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(level * OFFER_SWORD_PERCENT_PER_LEVEL, 0);
                });

        // 红羽同样没套 levelLimit，用原始等级
        StackDisplayRegistry.register(
                RED_FEATHERED,
                new StackDisplayRegistry.Info(RED_FEATHERED_NAME_KEY, RED_FEATHERED_COLOR),
                (player, ctx) -> {
                    int level = mainHandLevelById(ctx, RED_FEATHERED_ID);
                    if (level <= 0 || !isLowHealth(player)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    return new StackDisplayRegistry.Stacks(level * RED_FEATHERED_PERCENT_PER_LEVEL, 0);
                });

        StackDisplayRegistry.register(
                BLUE_FEATHERED,
                new StackDisplayRegistry.Info(BLUE_FEATHERED_NAME_KEY, BLUE_FEATHERED_COLOR),
                (player, ctx) -> {
                    int level = mainHandLevelById(ctx, BLUE_FEATHERED_ID);
                    if (level <= 0 || !isLowHealth(player)) {
                        return StackDisplayRegistry.Stacks.NONE;
                    }
                    int effective = Math.min(level, BLUE_FEATHERED_MAX_LEVEL);
                    return new StackDisplayRegistry.Stacks(effective * BLUE_FEATHERED_PERCENT_PER_LEVEL, 0);
                });
    }

    // 客户端 isDay() 恒为白天，所以走 DayNightUtil；服务端口径同碎星的 !level().isDay()
    private static boolean isNight(@Nonnull Player player) {
        return !DayNightUtil.isDay(player.level());
    }

    private static boolean isLowHealth(@Nonnull Player player) {
        return player.getHealth() <= player.getMaxHealth() * FEATHERED_HEALTH_THRESHOLD;
    }

    // 查询和 EnchantmentVowedRevenge 用同一个 EntityUtil.getNearbyEntities、同一组参数，数出来才对得上。
    // 缓存 10 刻：StackDisplayManager 每几刻就轮询一次，不缓存的话人多时每秒多出几百次 AABB 查询。
    private static int countNearby(@Nonnull Player player, int radius) {
        long now = player.level().getGameTime();
        UUID uuid = player.getUUID();
        NearbyCount cached = NEARBY_CACHE.get(uuid);
        if (cached != null && now - cached.gameTime() < VOWED_REVENGE_CACHE_TICKS) {
            return cached.count();
        }

        List<LivingEntity> entities = EntityUtil.getNearbyEntities(
                LivingEntity.class,
                player,
                radius,
                entity -> !entity.equals(player)
        );
        int count = Math.min(entities.size(), VOWED_REVENGE_MAX);
        NEARBY_CACHE.put(uuid, new NearbyCount(now, count));
        return count;
    }

    private static int mainHandLevelById(@Nonnull EquipmentEnchantContext ctx, @Nonnull String enchId) {
        return ctx.mainHandLevel(resolveEnchantment(enchId));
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

    @pers.roinflam.carianstyle.bus.EventBusSubscriber
    public static final class CacheCleanup {

        private CacheCleanup() {
        }

        @pers.roinflam.carianstyle.bus.SubscribeEvent
        public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
            NEARBY_CACHE.remove(event.getEntity().getUUID());
        }
    }
}
