package pers.roinflam.carianstyle.annotation.context;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.LivingDeathEvent;
import pers.roinflam.carianstyle.event.LivingHealEvent;
import pers.roinflam.carianstyle.event.damage.LivingAttackEvent;
import pers.roinflam.carianstyle.event.damage.LivingDamageEvent;
import pers.roinflam.carianstyle.event.damage.LivingHurtEvent;
import pers.roinflam.carianstyle.event.CriticalHitEvent;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public class EnchantmentContext {

    private final Object originalEvent;

    private final LivingEntity enchantmentHolder;

    private final ItemStack enchantedItem;

    private final int enchantmentLevel;

    private final Level world;

    @Nullable
    private final LivingEntity attacker;

    @Nullable
    private final LivingEntity victim;

    @Nullable
    private final DamageSource damageSource;

    private final boolean isAttacker;

    public EnchantmentContext(
            @Nonnull Object event,
            @Nonnull LivingEntity holder,
            @Nonnull ItemStack item,
            int level,
            @Nullable LivingEntity attacker,
            @Nullable LivingEntity victim,
            @Nullable DamageSource damageSource
    ) {
        this.originalEvent = event;
        this.enchantmentHolder = holder;
        this.enchantedItem = item;
        this.enchantmentLevel = level;
        this.world = holder.level();
        this.attacker = attacker;
        this.victim = victim;
        this.damageSource = damageSource;
        this.isAttacker = holder.equals(attacker);
    }

    public EnchantmentContext(
            @Nonnull Object event,
            @Nonnull LivingEntity holder,
            @Nonnull ItemStack item,
            int level
    ) {
        this(event, holder, item, level, null, null, null);
    }

    @SuppressWarnings("unchecked")
    public <T> T getOriginalEvent() {
        return (T) originalEvent;
    }

    @Nonnull
    public LivingEntity getHolder() {
        return enchantmentHolder;
    }

    @Nonnull
    public ItemStack getEnchantedItem() {
        return enchantedItem;
    }

    public int getLevel() {
        return enchantmentLevel;
    }

    @Nonnull
    public Level getWorld() {
        return world;
    }

    @Nullable
    public LivingEntity getAttacker() {
        return attacker;
    }

    @Nullable
    public LivingEntity getVictim() {
        return victim;
    }

    @Nullable
    public DamageSource getDamageSource() {
        return damageSource;
    }

    public boolean isAttacker() {
        return isAttacker;
    }

    public boolean isVictim() {
        return !isAttacker && victim != null;
    }

    @Nullable
    public LivingEntity getOpponent() {
        if (isAttacker) {
            return victim;
        } else {
            return attacker;
        }
    }

    public boolean isHolderBlocking() {
        return enchantmentHolder.isUsingItem() &&
                enchantmentHolder.getUseItem().getItem() instanceof ShieldItem;
    }

    public boolean isVictimBlocking() {
        return victim != null && victim.isUsingItem() &&
                victim.getUseItem().getItem() instanceof ShieldItem;
    }

    public boolean isHolderBurning() {
        return enchantmentHolder.isOnFire();
    }

    public boolean isMagicDamage() {
        return damageSource != null && (damageSource.getMsgId().contains("magic") || damageSource.is(DamageTypeTags.WITCH_RESISTANT_TO));
    }

    public boolean canHarmInCreative() {
        return damageSource != null &&
                damageSource.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    public boolean isDaytime() {
        return world.isDay();
    }

    public boolean isRaining() {
        return world.isRaining();
    }

    public boolean isThundering() {
        return world.isThundering();
    }

    public boolean holderHasPotion(@Nonnull MobEffect effect) {
        return enchantmentHolder.hasEffect(effect);
    }

    public boolean opponentHasPotion(@Nonnull MobEffect effect) {
        LivingEntity opponent = getOpponent();
        return opponent != null && opponent.hasEffect(effect);
    }

    public void addDamage(float amount) {
        if (originalEvent instanceof LivingHurtEvent) {
            LivingHurtEvent event = (LivingHurtEvent) originalEvent;
            event.setAmount(event.getAmount() + amount);
        } else if (originalEvent instanceof LivingDamageEvent) {
            LivingDamageEvent event = (LivingDamageEvent) originalEvent;
            event.setAmount(event.getAmount() + amount);
        }
    }

    public void reduceDamage(float amount) {
        addDamage(-amount);
    }

    public void multiplyDamage(float multiplier) {
        if (originalEvent instanceof LivingHurtEvent) {
            LivingHurtEvent event = (LivingHurtEvent) originalEvent;
            event.setAmount(event.getAmount() * multiplier);
        } else if (originalEvent instanceof LivingDamageEvent) {
            LivingDamageEvent event = (LivingDamageEvent) originalEvent;
            event.setAmount(event.getAmount() * multiplier);
        }
    }

    public void setDamage(float amount) {
        if (originalEvent instanceof LivingHurtEvent) {
            LivingHurtEvent event = (LivingHurtEvent) originalEvent;
            event.setAmount(amount);
        } else if (originalEvent instanceof LivingDamageEvent) {
            LivingDamageEvent event = (LivingDamageEvent) originalEvent;
            event.setAmount(amount);
        }
    }

    public float getDamage() {
        if (originalEvent instanceof LivingHurtEvent) {
            return ((LivingHurtEvent) originalEvent).getAmount();
        } else if (originalEvent instanceof LivingDamageEvent) {
            return ((LivingDamageEvent) originalEvent).getAmount();
        }
        return 0.0f;
    }

    public void cancelEvent() {
        if (originalEvent instanceof LivingAttackEvent) {
            ((LivingAttackEvent) originalEvent).setCanceled(true);
        } else if (originalEvent instanceof LivingHurtEvent) {
            ((LivingHurtEvent) originalEvent).setCanceled(true);
        } else if (originalEvent instanceof LivingDamageEvent) {
            ((LivingDamageEvent) originalEvent).setCanceled(true);
        } else if (originalEvent instanceof LivingDeathEvent) {
            ((LivingDeathEvent) originalEvent).setCanceled(true);
        }
    }

    public void knockback(double strength) {
        LivingEntity opponent = getOpponent();
        if (opponent != null && enchantmentHolder != null) {
            // knockback 会把 (dx, dz) 归一化后从速度里减掉，所以传 holder - opponent 才是把对手推开
            double dx = enchantmentHolder.getX() - opponent.getX();
            double dz = enchantmentHolder.getZ() - opponent.getZ();
            opponent.knockback(strength, dx, dz);
        }
    }

    public void knockback(@Nonnull LivingEntity target, double strength) {
        if (enchantmentHolder != null) {
            // 方向同上，knockback 内部会取反
            double dx = enchantmentHolder.getX() - target.getX();
            double dz = enchantmentHolder.getZ() - target.getZ();
            target.knockback(strength, dx, dz);
        }
    }

    public void healHolder(float amount) {
        if (enchantmentHolder != null) {
            enchantmentHolder.heal(amount);
        }
    }

    public void healOpponent(float amount) {
        LivingEntity opponent = getOpponent();
        if (opponent != null) {
            opponent.heal(amount);
        }
    }

    public void setHealAmount(float amount) {
        if (originalEvent instanceof LivingHealEvent) {
            ((LivingHealEvent) originalEvent).setAmount(amount);
        }
    }

    public float getHealAmount() {
        if (originalEvent instanceof LivingHealEvent) {
            return ((LivingHealEvent) originalEvent).getAmount();
        }
        return 0.0f;
    }

    public void addPotionToHolder(@Nonnull MobEffect effect, int duration, int amplifier) {
        if (enchantmentHolder != null) {
            enchantmentHolder.addEffect(new MobEffectInstance(effect, duration, amplifier));
        }
    }

    public void addPotionToOpponent(@Nonnull MobEffect effect, int duration, int amplifier) {
        LivingEntity opponent = getOpponent();
        if (opponent != null) {
            opponent.addEffect(new MobEffectInstance(effect, duration, amplifier));
        }
    }

    public void removePotionFromHolder(@Nonnull MobEffect effect) {
        if (enchantmentHolder != null) {
            enchantmentHolder.removeEffect(effect);
        }
    }

    @Nullable
    public MobEffectInstance getHolderPotionEffect(@Nonnull MobEffect effect) {
        if (enchantmentHolder != null) {
            return enchantmentHolder.getEffect(effect);
        }
        return null;
    }

    public float getHolderHealth() {
        return enchantmentHolder.getHealth();
    }

    public float getHolderMaxHealth() {
        return enchantmentHolder.getMaxHealth();
    }

    public float getHolderHealthPercentage() {
        return enchantmentHolder.getHealth() / enchantmentHolder.getMaxHealth();
    }

    public void setHolderHealth(float health) {
        enchantmentHolder.setHealth(health);
    }

    public float getOpponentHealth() {
        LivingEntity opponent = getOpponent();
        return opponent != null ? opponent.getHealth() : 0.0f;
    }

    public float getOpponentMaxHealth() {
        LivingEntity opponent = getOpponent();
        return opponent != null ? opponent.getMaxHealth() : 0.0f;
    }

    @Nullable
    public Player getHolderAsPlayer() {
        return enchantmentHolder instanceof Player ? (Player) enchantmentHolder : null;
    }

    public boolean isHolderPlayer() {
        return enchantmentHolder instanceof Player;
    }

    public void setCriticalDamageModifier(float modifier) {
        if (originalEvent instanceof CriticalHitEvent) {
            ((CriticalHitEvent) originalEvent).setDamageMultiplier(modifier);
        }
    }

    public float getCriticalDamageModifier() {
        if (originalEvent instanceof CriticalHitEvent) {
            return ((CriticalHitEvent) originalEvent).getDamageMultiplier();
        }
        return 1.0f;
    }
}
