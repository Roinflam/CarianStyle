package pers.roinflam.carianstyle.potion;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.event.damage.LivingDamageEvent;
import pers.roinflam.carianstyle.event.LivingDeathEvent;
import pers.roinflam.carianstyle.event.LivingHealEvent;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.base.potion.icon.IconBase;
import pers.roinflam.carianstyle.enchantment.EnchantmentAeonia;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.source.NewDamageSource;
import pers.roinflam.carianstyle.utils.java.random.RandomUtil;
import pers.roinflam.carianstyle.utils.util.EntityUtil;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@EventBusSubscriber
public class MobEffectScarletRot extends IconBase {

    // applyEffectTick 每 20 刻一次，缓存 3 秒扫描就降到 1/3；代价是艾奥尼亚持有者进出 32 格最多晚 3 秒生效
    private static final long AEONIA_CACHE_TTL_TICKS = 60L;

    // 不另挂 tick 清缓存，超过这个数才在写入时顺手清过期项；同时中猩红腐败的实体一般到不了这个数
    private static final int AEONIA_CACHE_SWEEP_THRESHOLD = 128;

    // 只在服务端主线程用，ConcurrentHashMap 是防混合端跨线程调用
    private static final Map<UUID, AeoniaCacheEntry> AEONIA_CACHE = new ConcurrentHashMap<>();

    private record AeoniaCacheEntry(boolean result, long expiryTick) {
    }

    public MobEffectScarletRot(boolean isBadEffectIn, int liquidColorIn) {
        super(isBadEffectIn ? MobEffectCategory.HARMFUL : MobEffectCategory.BENEFICIAL, liquidColorIn);

        this.addAttributeModifier(
                Attributes.ARMOR,
                "4ffde3df-c955-f645-d34b-814fda024326",
                -0.5,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
        this.addAttributeModifier(
                Attributes.ARMOR_TOUGHNESS,
                "0b4792a8-c918-bf55-5c7a-62a83b54e569",
                -0.5,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
    }

    private static Enchantment getAeoniaEnchantment() {
        return EnchantmentRegistry.getEnchantmentByClass(EnchantmentAeonia.class);
    }

    private static boolean hasAeoniaHolderNearby(@Nonnull LivingEntity center) {
        long now = center.level().getGameTime();
        UUID id = center.getUUID();

        AeoniaCacheEntry cached = AEONIA_CACHE.get(id);
        if (cached != null && now < cached.expiryTick()) {
            return cached.result();
        }

        boolean result = scanForAeoniaHolder(center);

        if (AEONIA_CACHE.size() > AEONIA_CACHE_SWEEP_THRESHOLD) {
            sweepExpired(now);
        }
        AEONIA_CACHE.put(id, new AeoniaCacheEntry(result, now + AEONIA_CACHE_TTL_TICKS));
        return result;
    }

    private static boolean scanForAeoniaHolder(@Nonnull LivingEntity center) {
        Enchantment aeonia = getAeoniaEnchantment();
        if (aeonia == null) {
            return false;
        }

        @Nonnull List<LivingEntity> entities = EntityUtil.getNearbyEntities(
                LivingEntity.class,
                center,
                32
        );
        for (LivingEntity entityLivingBase : entities) {
            ItemStack mainHand = entityLivingBase.getMainHandItem();
            // isEnchanted 不解析 NBT，先筛掉空手和没附魔的，省掉大部分 getItemEnchantmentLevel
            if (mainHand.isEmpty() || !mainHand.isEnchanted()) {
                continue;
            }
            if (EnchantmentHelper.getItemEnchantmentLevel(aeonia, mainHand) > 0) {
                return true;
            }
        }
        return false;
    }

    private static void sweepExpired(long now) {
        AEONIA_CACHE.entrySet().removeIf(e -> now >= e.getValue().expiryTick());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingHeal(@Nonnull LivingHealEvent evt) {
        if (!evt.getEntity().level().isClientSide) {
            LivingEntity healer = evt.getEntity();
            if (healer.hasEffect(CarianStylePotion.SCARLET_ROT.get())) {
                evt.setAmount(evt.getAmount() * 0.75f);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDamage(@Nonnull LivingDamageEvent evt) {
        if (!evt.getEntity().level().isClientSide) {
            if (evt.getSource().getDirectEntity() instanceof LivingEntity) {
                LivingEntity attacker = (LivingEntity) evt.getSource().getDirectEntity();
                MobEffectInstance potionEffect = attacker.getEffect(CarianStylePotion.SCARLET_ROT.get());
                if (potionEffect != null) {
                    if (RandomUtil.percentageChance(25)) {
                        if (hasAeoniaHolderNearby(attacker)) {
                            LivingEntity hurter = evt.getEntity();
                            hurter.addEffect(new MobEffectInstance(
                                    CarianStylePotion.SCARLET_ROT.get(),
                                    potionEffect.getDuration(),
                                    potionEffect.getAmplifier()
                            ));
                        }
                    }
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(@Nonnull LivingDeathEvent evt) {
        if (!evt.getEntity().level().isClientSide) {
            LivingEntity dead = evt.getEntity();
            MobEffectInstance potionEffect = dead.getEffect(CarianStylePotion.SCARLET_ROT.get());
            if (potionEffect != null) {
                if (hasAeoniaHolderNearby(dead)) {
                    @Nonnull List<LivingEntity> entities = EntityUtil.getNearbyEntities(
                            LivingEntity.class,
                            dead,
                            16
                    );
                    for (LivingEntity target : new ArrayList<>(entities)) {
                        if (RandomUtil.percentageChance(50)) {
                            target.addEffect(new MobEffectInstance(
                                    CarianStylePotion.SCARLET_ROT.get(),
                                    200,
                                    potionEffect.getAmplifier()
                            ));
                        }
                    }
                }
                AEONIA_CACHE.remove(dead.getUUID());
            }
        }
    }

    @Override
    public void applyEffectTick(@Nonnull LivingEntity entityLivingBaseIn, int amplifier) {
        if (!entityLivingBaseIn.level().isClientSide) {
            if (entityLivingBaseIn.getRemainingFireTicks() <= 0 || RandomUtil.percentageChance(25)) {
                float damage = entityLivingBaseIn.getHealth() * 0.03f + entityLivingBaseIn.getMaxHealth() * 0.00075f;
                damage += damage * amplifier * 0.33;

                if (hasAeoniaHolderNearby(entityLivingBaseIn)) {
                    entityLivingBaseIn.hurt(NewDamageSource.scarletRot(entityLivingBaseIn.level()), damage * 2.5f);
                    return;
                }
                entityLivingBaseIn.hurt(NewDamageSource.scarletRot(entityLivingBaseIn.level()), damage);
            }
        }
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return duration % 20 == 0;
    }
}
