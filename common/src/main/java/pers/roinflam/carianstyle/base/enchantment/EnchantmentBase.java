package pers.roinflam.carianstyle.base.enchantment;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.event.damage.LivingAttackEvent;
import pers.roinflam.carianstyle.event.damage.LivingDamageEvent;
import pers.roinflam.carianstyle.event.damage.LivingHurtEvent;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.init.CarianStyleEnchantments;
import pers.roinflam.carianstyle.platform.CustomEnchantCategory;
import pers.roinflam.carianstyle.platform.Services;
import pers.roinflam.carianstyle.utils.util.LogUtil;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Map;

public abstract class EnchantmentBase extends Enchantment {

    protected final EnchantmentRarity enchantmentRarity;

    @Nullable
    protected final AutoRegisterEnchantment annotation;

    // 最低位是结果（1 = 禁用），其余位是算出它时的 ConfigLoader.bakeGeneration()，0 = 没算过。
    // 压在一个 int 里：配置在文件监视线程上重载，拆成两个字段的话服务端线程可能读到新版本号配旧结果。
    private int disabledCacheStamp = 0;

    private final boolean[] activeSlots;

    // Fabric 上 category 字段只是 BREAKABLE，附魔台按这个判
    @Nullable
    private final CustomEnchantCategory customCategory;

    protected EnchantmentBase(@Nonnull EnchantmentCategory category, @Nonnull EquipmentSlot[] slots) {
        // COMMON 只是占位：Enchantment.rarity 是 private final，super() 时又拿不到子类注解，
        // 真正的权重由覆写的 getRarity() 给。
        super(Rarity.COMMON, category, slots);
        this.activeSlots = activeSlotsOf(slots);

        this.annotation = this.getClass().getAnnotation(AutoRegisterEnchantment.class);
        this.customCategory = annotation != null ? CustomEnchantCategory.byName(annotation.customType()) : null;

        if (annotation != null) {
            this.enchantmentRarity = annotation.rarity();
            CarianStyleEnchantments.ENCHANTMENTS.add(this);
            LogUtil.debug("卡利亚式附魔 - 通过注解注册附魔: %s", annotation.id());
        } else {
            this.enchantmentRarity = EnchantmentRarity.UNCOMMON;
            LogUtil.warn("卡利亚式附魔 - 附魔类 %s 未使用AutoRegisterEnchantment注解",
                    this.getClass().getSimpleName());
        }
    }

    // 只认声明的槽位：胸甲附魔按件结算，不限槽位的话穿一件、两手各拿一件就叠三次。
    // 主副手算同一类（双持，1.12.2 起就这样）；两手都有时只结算等级高的，见 EnchantmentEventHandler#shadowedByOtherHand。
    public boolean worksIn(@Nonnull EquipmentSlot slot) {
        int i = slot.ordinal();
        return i < activeSlots.length && activeSlots[i];
    }

    private static boolean[] activeSlotsOf(@Nonnull EquipmentSlot[] slots) {
        boolean[] active = new boolean[EquipmentSlot.values().length];
        for (EquipmentSlot slot : slots) {
            if (slot.getType() == EquipmentSlot.Type.HAND) {
                active[EquipmentSlot.MAINHAND.ordinal()] = true;
                active[EquipmentSlot.OFFHAND.ordinal()] = true;
            } else {
                active[slot.ordinal()] = true;
            }
        }
        return active;
    }

    protected EnchantmentBase(@Nonnull Rarity rarityIn, @Nonnull EnchantmentCategory category,
                              @Nonnull EquipmentSlot[] slots, String name) {
        super(rarityIn, category, slots);
        this.activeSlots = activeSlotsOf(slots);
        this.annotation = null;
        this.customCategory = null;

        switch (rarityIn) {
            case RARE:
                this.enchantmentRarity = EnchantmentRarity.RARE;
                break;
            case VERY_RARE:
                this.enchantmentRarity = EnchantmentRarity.VERY_RARE;
                break;
            case UNCOMMON:
            default:
                this.enchantmentRarity = EnchantmentRarity.UNCOMMON;
        }

        CarianStyleEnchantments.ENCHANTMENTS.add(this);
        LogUtil.debug("卡利亚式附魔 - 通过传统方式注册附魔: %s", name);
    }

    // 原版附魔台按这个权重抽（COMMON=10、UNCOMMON=5、RARE=2、VERY_RARE=1）；不映射的话模组附魔全是 10，把原版附魔挤出候选池。
    // 铁砧合书的费用也读它，RARE、VERY_RARE 档会跟着变贵。
    @Override
    @Nonnull
    public Rarity getRarity() {
        // 配置关掉时退回 super 存的值，注解注册的就是占位的 COMMON
        if (!ConfigLoader.useVanillaRarityWeight) {
            return super.getRarity();
        }

        switch (enchantmentRarity) {
            case VERY_RARE:
                return Rarity.VERY_RARE;
            case RARE:
                return Rarity.RARE;
            case UNCOMMON:
            default:
                return Rarity.UNCOMMON;
        }
    }

    // 配置还没加载（版本号为 0）时不缓存，免得「未禁用」一直留着。
    // bake() 先换数组再加版本号：重载时正在算的结果带的是旧版本号，下次对不上会重算。
    public boolean isDisabled() {
        if (annotation == null) {
            return false;
        }

        // 先读版本号再读数组：读到新版本号时一定能看到新数组
        int generation = ConfigLoader.bakeGeneration();
        int stamp = disabledCacheStamp;
        if (generation != 0 && (stamp >>> 1) == generation) {
            return (stamp & 1) != 0;
        }

        boolean disabled = ConfigLoader.isEnchantmentUninstalled(annotation.id());
        if (generation != 0) {
            disabledCacheStamp = (generation << 1) | (disabled ? 1 : 0);
        }
        return disabled;
    }

    public void invalidateDisabledCache() {
        disabledCacheStamp = 0;
    }

    public static boolean isEnchantmentDisabled(@Nullable Enchantment enchantment) {
        if (enchantment == null) {
            return true;
        }
        if (enchantment instanceof EnchantmentBase base) {
            return base.isDisabled();
        }
        return false;
    }

    public static void invalidateAllDisabledCaches() {
        for (Enchantment enchantment : CarianStyleEnchantments.ENCHANTMENTS) {
            if (enchantment instanceof EnchantmentBase base) {
                base.invalidateDisabledCache();
            }
        }
    }

    // 这两个方法不能加 @Override：原版没有它们（是 Forge 补丁加的），代码挪进只对原版编译的 common 后，
    // 在 Forge 上靠同名同签名覆写补丁方法，在 Fabric 上由附魔台、canEnchant 的 mixin 调。测试台有反射断言盯着覆写是否生效。
    public boolean canApplyAtEnchantingTable(@Nonnull ItemStack stack) {
        if (isDisabled()) {
            return false;
        }
        return Services.platform().defaultTableCheck(this, stack, customCategory);
    }

    public boolean isAllowedOnBooks() {
        // Forge 补丁里的默认实现恒为 true
        return !isDisabled();
    }

    // 1.20.1 的村民附魔书交易不看权重，可交易的附魔等概率抽；一百多个全进池，经验修补的概率会掉到四分之一左右。
    // 附魔台、战利品箱走 isDiscoverable()，不受影响。
    @Override
    public boolean isTradeable() {
        if (isDisabled()) {
            return false;
        }
        if (!ConfigLoader.allowVillagerBookTrade) {
            return false;
        }
        return super.isTradeable();
    }

    @Override
    public boolean isDiscoverable() {
        if (isDisabled()) {
            return false;
        }
        return super.isDiscoverable();
    }

    @Override
    public int getMaxLevel() {
        return enchantmentRarity.getMaxLevel();
    }

    // 只按这一件上的等级算；护甲类是几件加起来再衰减，穿一套时以百科的说明为准
    @Override
    public Component getFullname(int level) {
        Component name = super.getFullname(level);
        if (!LevelDecay.showInName()) {
            return name;
        }
        int effective = LevelDecay.apply(this, level);
        if (effective == level) {
            return name;
        }
        return name.copy().append(Component.translatable("carianstyle.level_decay.effective", effective)
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        if (annotation != null && annotation.baseEnchantability() != -1) {
            return (int) ((annotation.baseEnchantability() +
                    (enchantmentLevel - 1) * annotation.levelMultiplier()) *
                    ConfigLoader.enchantingDifficulty);
        }
        return enchantmentRarity.calculateEnchantability(enchantmentLevel, ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) * 2;
    }

    @Override
    public boolean isTreasureOnly() {
        if (annotation != null && annotation.forceTreasure()) {
            return true;
        }

        switch (enchantmentRarity) {
            case VERY_RARE:
                return ConfigLoader.isTreasureVeryRaryEnchantment || super.isTreasureOnly();
            case RARE:
                return ConfigLoader.isTreasureRaryEnchantment || super.isTreasureOnly();
            case UNCOMMON:
                return ConfigLoader.isTreasureUncommonEnchantment || super.isTreasureOnly();
            default:
                return super.isTreasureOnly();
        }
    }

    @Override
    public boolean isCurse() {
        if (annotation != null && annotation.isCurse()) {
            return true;
        }
        return super.isCurse();
    }

    @Override
    protected boolean checkCompatibility(@Nonnull Enchantment other) {
        if (!super.checkCompatibility(other)) {
            return false;
        }

        if (annotation == null) {
            return true;
        }

        for (Class<?> allowedClass : annotation.allowWith()) {
            if (allowedClass.isInstance(other)) {
                return true;
            }
        }

        AutoRegisterEnchantment otherAnnotation = other.getClass().getAnnotation(AutoRegisterEnchantment.class);
        if (otherAnnotation != null) {
            if (annotation.category() == otherAnnotation.category() &&
                    annotation.category() != pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL) {
                return false;
            }
        }

        for (Class<?> conflictClass : annotation.conflictsWith()) {
            if (conflictClass.isInstance(other)) {
                return false;
            }
        }

        return true;
    }

    protected int getEnchantmentLevelFromWeapon(@Nonnull LivingEntity entity) {
        ItemStack mainHand = entity.getItemInHand(InteractionHand.MAIN_HAND);
        ItemStack offHand = entity.getItemInHand(InteractionHand.OFF_HAND);

        int level = 0;

        if (!mainHand.isEmpty()) {
            level = Math.max(level, EnchantmentHelper.getItemEnchantmentLevel(this, mainHand));
        }

        if (!offHand.isEmpty()) {
            level = Math.max(level, EnchantmentHelper.getItemEnchantmentLevel(this, offHand));
        }

        return applyLevelLimit(level);
    }

    protected int getEnchantmentLevelFromArmor(@Nonnull LivingEntity entity) {
        int totalLevel = 0;

        for (ItemStack armor : entity.getArmorSlots()) {
            if (!armor.isEmpty()) {
                totalLevel += EnchantmentHelper.getItemEnchantmentLevel(this, armor);
            }
        }

        return applyLevelLimit(totalLevel);
    }

    public int applyLevelLimit(int level) {
        return applyLevelLimit(level, 10);
    }

    // 先衰减再钳：钳的是实际生效等级，反过来的话钳到 10 级以后还会再打一次折
    public int applyLevelLimit(int level, int cap) {
        return applyLevelLimit(this, level, cap);
    }

    public static int applyLevelLimit(Enchantment enchantment, int level, int cap) {
        level = LevelDecay.apply(enchantment, level);
        if (ConfigLoader.levelLimit) {
            return Math.min(level, cap);
        }
        return level;
    }

    // 给分发器按件回调、效果只结算一次的附魔用：回调里的 level 是扫到的第一件（靴子优先），不一定最高
    protected int highestLevel(@Nonnull LivingEntity holder) {
        int highest = 0;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            highest = Math.max(highest,
                    applyLevelLimit(EnchantmentHelper.getItemEnchantmentLevel(this, holder.getItemBySlot(slot))));
        }
        return highest;
    }

    // 回调里用：分发器传进来的 level 已经衰减过一次，再衰减就打两次折
    public static int capLevel(int level, int cap) {
        if (ConfigLoader.levelLimit) {
            return Math.min(level, cap);
        }
        return level;
    }

    public static int decayLevel(Enchantment enchantment, int level) {
        return LevelDecay.apply(enchantment, level);
    }

    // 不要求恰好等于 1：网络抖动时客户端蓄力满了，服务端可能只有 0.95
    protected boolean isJustSwung(@Nonnull Player player) {
        return isFullyCharged(player);
    }

    // Forge 47.4.13 的 Player#attack 在最末尾才清零攻击冷却，同一下挥击的整条事件链读到的都是出手前的蓄力。
    // 要消耗蓄力别在事件里直接清零（同一下后面的判断会全失效），用 AttackCooldownHelper.resetNextTick / spendSwing。
    public static boolean isFullyCharged(@Nullable LivingEntity holder) {
        if (!(holder instanceof Player player)) {
            return true;
        }
        return player.getAttackStrengthScale(0.5F) > 0.9F;
    }

    // 同类指同一种实体：玩家不波及别的玩家，僵尸不烧僵尸；宠物、坐骑只放过持有者自己的。
    // 被直接命中的目标不走这里，吃什么由各附魔自己定。
    public static boolean isSameKindOrAlly(@Nullable LivingEntity attacker, @Nonnull LivingEntity other) {
        if (attacker == null) {
            return false;
        }
        if (other == attacker || other.getType() == attacker.getType()) {
            return true;
        }
        if (attacker.isAlliedTo(other)) {
            return true;
        }
        return other instanceof OwnableEntity pet && attacker.getUUID().equals(pet.getOwnerUUID());
    }

    protected void onAttackHighest(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDefendHighest(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onAttackHigh(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDefendHigh(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onAttack(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDefend(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onAttackLow(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDefendLow(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onAttackLowest(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDefendLowest(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onHurtAsAttackerHighest(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onHurtAsVictimHighest(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onHurtAsAttackerHigh(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onHurtAsVictimHigh(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onHurtAsAttacker(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onHurtAsVictim(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onHurtAsAttackerLow(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onHurtAsVictimLow(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onHurtAsAttackerLowest(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onHurtAsVictimLowest(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDamageAsAttackerHighest(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDamageAsVictimHighest(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDamageAsAttackerHigh(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDamageAsVictimHigh(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDamageAsAttacker(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDamageAsVictim(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDamageAsAttackerLow(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDamageAsVictimLow(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDamageAsAttackerLowest(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDamageAsVictimLowest(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onDeath(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onHeal(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onPlayerTick(@Nonnull EnchantmentContext ctx, int level) {
    }

    protected void onCriticalHit(@Nonnull EnchantmentContext ctx, int level) {
    }

    // handle* 三个只为兼容留着，EnchantmentEventHandler 已经不走它们，直接调 dispatch*

    public static void handleLivingAttack(@Nonnull LivingAttackEvent event, @Nonnull EventPriority priority) {
        if (event.getEntity().level().isClientSide) {
            return;
        }

        DamageSource source = event.getSource();
        LivingEntity victim = event.getEntity();

        if (source.getDirectEntity() instanceof LivingEntity) {
            LivingEntity attacker = (LivingEntity) source.getDirectEntity();
            processEntityEnchantments(attacker, victim, source, event, priority, true);
        } else if (source.getEntity() instanceof LivingEntity) {
            LivingEntity attacker = (LivingEntity) source.getEntity();
            processEntityEnchantments(attacker, victim, source, event, priority, true);
        }

        processEntityEnchantments(victim, victim, source, event, priority, false);
    }

    public static void handleLivingHurt(@Nonnull LivingHurtEvent event, @Nonnull EventPriority priority) {
        if (event.getEntity().level().isClientSide) {
            return;
        }

        DamageSource source = event.getSource();
        LivingEntity victim = event.getEntity();

        if (source.getDirectEntity() instanceof LivingEntity) {
            LivingEntity attacker = (LivingEntity) source.getDirectEntity();
            processEntityEnchantments(attacker, victim, source, event, priority, true);
        } else if (source.getEntity() instanceof LivingEntity) {
            LivingEntity attacker = (LivingEntity) source.getEntity();
            processEntityEnchantments(attacker, victim, source, event, priority, true);
        }

        processEntityEnchantments(victim, victim, source, event, priority, false);
    }

    public static void handleLivingDamage(@Nonnull LivingDamageEvent event, @Nonnull EventPriority priority) {
        if (event.getEntity().level().isClientSide) {
            return;
        }

        DamageSource source = event.getSource();
        LivingEntity victim = event.getEntity();

        if (source.getDirectEntity() instanceof LivingEntity) {
            LivingEntity attacker = (LivingEntity) source.getDirectEntity();
            processEntityEnchantments(attacker, victim, source, event, priority, true);
        } else if (source.getEntity() instanceof LivingEntity) {
            LivingEntity attacker = (LivingEntity) source.getEntity();
            processEntityEnchantments(attacker, victim, source, event, priority, true);
        }

        processEntityEnchantments(victim, victim, source, event, priority, false);
    }

    private static void processEntityEnchantments(
            @Nonnull LivingEntity holder,
            @Nullable LivingEntity victim,
            @Nullable DamageSource source,
            @Nonnull Object event,
            @Nonnull EventPriority priority,
            boolean isAttacker
    ) {
        if (isAttacker) {
            ItemStack mainHand = holder.getItemInHand(InteractionHand.MAIN_HAND);
            ItemStack offHand = holder.getItemInHand(InteractionHand.OFF_HAND);

            if (!mainHand.isEmpty()) {
                processItemEnchantments(mainHand, holder, victim, source, event, priority, true);
            }
            if (!offHand.isEmpty()) {
                processItemEnchantments(offHand, holder, victim, source, event, priority, true);
            }

            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND) {
                    continue;
                }
                ItemStack stack = holder.getItemBySlot(slot);
                if (!stack.isEmpty()) {
                    processItemEnchantments(stack, holder, victim, source, event, priority, true);
                }
            }
        } else {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                ItemStack stack = holder.getItemBySlot(slot);
                if (!stack.isEmpty()) {
                    processItemEnchantments(stack, holder, victim, source, event, priority, false);
                }
            }
        }
    }

    private static void processItemEnchantments(
            @Nonnull ItemStack stack,
            @Nonnull LivingEntity holder,
            @Nullable LivingEntity victim,
            @Nullable DamageSource source,
            @Nonnull Object event,
            @Nonnull EventPriority priority,
            boolean isAttacker
    ) {
        Map<Enchantment, Integer> enchantments = EnchantmentHelper.getEnchantments(stack);

        for (Enchantment enchantment : enchantments.keySet()) {
            if (!(enchantment instanceof EnchantmentBase)) {
                continue;
            }

            EnchantmentBase baseEnchantment = (EnchantmentBase) enchantment;

            if (baseEnchantment.isDisabled()) {
                continue;
            }

            int level = EnchantmentHelper.getItemEnchantmentLevel(enchantment, stack);
            level = baseEnchantment.applyLevelLimit(level);

            if (level <= 0) {
                continue;
            }

            LivingEntity attacker = isAttacker ? holder :
                    (source != null && source.getEntity() instanceof LivingEntity ?
                     (LivingEntity) source.getEntity() : null);

            EnchantmentContext ctx = new EnchantmentContext(
                    event, holder, stack, level,
                    attacker, victim, source
            );

            if (event instanceof LivingAttackEvent) {
                dispatchLivingAttackEvent(baseEnchantment, ctx, level, priority, isAttacker);
            } else if (event instanceof LivingHurtEvent) {
                dispatchLivingHurtEvent(baseEnchantment, ctx, level, priority, isAttacker);
            } else if (event instanceof LivingDamageEvent) {
                dispatchLivingDamageEvent(baseEnchantment, ctx, level, priority, isAttacker);
            }
        }
    }

    public static void dispatchLivingAttackEvent(
            @Nonnull EnchantmentBase enchantment,
            @Nonnull EnchantmentContext ctx,
            int level,
            @Nonnull EventPriority priority,
            boolean isAttacker
    ) {
        if (enchantment.isDisabled()) {
            return;
        }

        switch (priority) {
            case HIGHEST:
                if (isAttacker) {
                    enchantment.onAttackHighest(ctx, level);
                } else {
                    enchantment.onDefendHighest(ctx, level);
                }
                break;
            case HIGH:
                if (isAttacker) {
                    enchantment.onAttackHigh(ctx, level);
                } else {
                    enchantment.onDefendHigh(ctx, level);
                }
                break;
            case NORMAL:
                if (isAttacker) {
                    enchantment.onAttack(ctx, level);
                } else {
                    enchantment.onDefend(ctx, level);
                }
                break;
            case LOW:
                if (isAttacker) {
                    enchantment.onAttackLow(ctx, level);
                } else {
                    enchantment.onDefendLow(ctx, level);
                }
                break;
            case LOWEST:
                if (isAttacker) {
                    enchantment.onAttackLowest(ctx, level);
                } else {
                    enchantment.onDefendLowest(ctx, level);
                }
                break;
        }
    }

    public static void dispatchLivingHurtEvent(
            @Nonnull EnchantmentBase enchantment,
            @Nonnull EnchantmentContext ctx,
            int level,
            @Nonnull EventPriority priority,
            boolean isAttacker
    ) {
        if (enchantment.isDisabled()) {
            return;
        }

        switch (priority) {
            case HIGHEST:
                if (isAttacker) {
                    enchantment.onHurtAsAttackerHighest(ctx, level);
                } else {
                    enchantment.onHurtAsVictimHighest(ctx, level);
                }
                break;
            case HIGH:
                if (isAttacker) {
                    enchantment.onHurtAsAttackerHigh(ctx, level);
                } else {
                    enchantment.onHurtAsVictimHigh(ctx, level);
                }
                break;
            case NORMAL:
                if (isAttacker) {
                    enchantment.onHurtAsAttacker(ctx, level);
                } else {
                    enchantment.onHurtAsVictim(ctx, level);
                }
                break;
            case LOW:
                if (isAttacker) {
                    enchantment.onHurtAsAttackerLow(ctx, level);
                } else {
                    enchantment.onHurtAsVictimLow(ctx, level);
                }
                break;
            case LOWEST:
                if (isAttacker) {
                    enchantment.onHurtAsAttackerLowest(ctx, level);
                } else {
                    enchantment.onHurtAsVictimLowest(ctx, level);
                }
                break;
        }
    }

    public static void dispatchLivingDamageEvent(
            @Nonnull EnchantmentBase enchantment,
            @Nonnull EnchantmentContext ctx,
            int level,
            @Nonnull EventPriority priority,
            boolean isAttacker
    ) {
        if (enchantment.isDisabled()) {
            return;
        }

        switch (priority) {
            case HIGHEST:
                if (isAttacker) {
                    enchantment.onDamageAsAttackerHighest(ctx, level);
                } else {
                    enchantment.onDamageAsVictimHighest(ctx, level);
                }
                break;
            case HIGH:
                if (isAttacker) {
                    enchantment.onDamageAsAttackerHigh(ctx, level);
                } else {
                    enchantment.onDamageAsVictimHigh(ctx, level);
                }
                break;
            case NORMAL:
                if (isAttacker) {
                    enchantment.onDamageAsAttacker(ctx, level);
                } else {
                    enchantment.onDamageAsVictim(ctx, level);
                }
                break;
            case LOW:
                if (isAttacker) {
                    enchantment.onDamageAsAttackerLow(ctx, level);
                } else {
                    enchantment.onDamageAsVictimLow(ctx, level);
                }
                break;
            case LOWEST:
                if (isAttacker) {
                    enchantment.onDamageAsAttackerLowest(ctx, level);
                } else {
                    enchantment.onDamageAsVictimLowest(ctx, level);
                }
                break;
        }
    }
}
