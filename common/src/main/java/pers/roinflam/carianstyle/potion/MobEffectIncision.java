package pers.roinflam.carianstyle.potion;

import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import pers.roinflam.carianstyle.event.LivingHealEvent;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.base.potion.icon.IconBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.enchantment.recollect.EnchantmentTimeReversal;
import pers.roinflam.carianstyle.init.CarianStylePotion;
import pers.roinflam.carianstyle.source.NewDamageSource;

import javax.annotation.Nonnull;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 每刻掉血引起的镜头抖动不是移速不同步造成的，在 MixinPlayerHurtTo 里处理
@EventBusSubscriber
public class MobEffectIncision extends IconBase {

    public static final UUID ID = UUID.fromString("0a6b62ca-ead9-3641-c4dd-a4d33daf5cc1");

    public static final String NAME = "potion.incision";

    private static final double SPEED_DECAY_FLOOR = 0.3;

    // 每刻改移速修饰就每刻多发一个属性同步包，5 刻一次省掉大半
    private static final int SPEED_DECAY_INTERVAL_TICKS = 5;

    // 每秒衰减 0.15，6 秒从 +120% 降到 +30%；改 SPEED_DECAY_INTERVAL_TICKS 要按比例改这里，乘积保持每刻 0.0075
    private static final double SPEED_DECAY_PER_STEP = 0.15 / 4.0;

    // 要穿过护甲和各种减伤后仍然致死；不用 Float.MAX_VALUE，后面的伤害计算会溢出成 NaN
    private static final float LETHAL_DAMAGE_MULTIPLIER = 10.0f;

    // 致命一击没打死的，记下一次可以再试的游戏刻
    private static final Map<LivingEntity, Long> LETHAL_RETRY_AT = Collections.synchronizedMap(new WeakHashMap<>());

    public MobEffectIncision(boolean isBadEffectIn, int liquidColorIn) {
        super(isBadEffectIn ? MobEffectCategory.HARMFUL : MobEffectCategory.BENEFICIAL, liquidColorIn);

        this.addAttributeModifier(
                Attributes.ATTACK_DAMAGE,
                "0788fd21-aade-d9dc-0daa-faee0f26e5ee",
                0.4,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
        this.addAttributeModifier(
                Attributes.ATTACK_SPEED,
                "07a1b38c-e245-d4c0-1e0e-6529582fbb6d",
                0.8,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
        this.addAttributeModifier(
                Attributes.ARMOR,
                "53c9ebac-b292-2d82-993a-cb183e208411",
                -0.75,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
        this.addAttributeModifier(
                Attributes.ARMOR_TOUGHNESS,
                "68d0f463-1a46-6e25-2ed1-c0aec31b641e",
                -0.75,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
    }

    @Override
    public void removeAttributeModifiers(@Nonnull LivingEntity entityLivingBaseIn,
                                         @Nonnull AttributeMap attributeMapIn,
                                         int amplifier) {
        AttributeInstance speedAttr = entityLivingBaseIn.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speedAttr != null) {
            speedAttr.removeModifier(ID);
        }
        super.removeAttributeModifiers(entityLivingBaseIn, attributeMapIn, amplifier);
    }

    @Override
    public void addAttributeModifiers(@Nonnull LivingEntity entityLivingBaseIn,
                                      @Nonnull AttributeMap attributeMapIn,
                                      int amplifier) {
        // 不加客户端守卫：客户端要靠这份移速修饰做移动预测，没有的话和服务端差得更远
        AttributeInstance speedAttr = entityLivingBaseIn.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speedAttr != null) {
            speedAttr.addTransientModifier(
                    new AttributeModifier(ID, NAME, 1.2, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
        super.addAttributeModifiers(entityLivingBaseIn, attributeMapIn, amplifier);
    }

    // 攻击、攻速、护甲韧性这几项修饰按 (amplifier + 1) 倍放大，别的途径给的高等级在这里截住
    @Override
    public double getAttributeModifierValue(int amplifier, @Nonnull AttributeModifier modifier) {
        int level = ConfigLoader.capEffectLevel(amplifier + 1, ConfigLoader.incisionMaxLevel);
        return super.getAttributeModifierValue(level - 1, modifier);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingHeal(@Nonnull LivingHealEvent evt) {
        if (evt.getEntity().level().isClientSide) {
            return;
        }

        LivingEntity healer = evt.getEntity();
        if (healer.hasEffect(CarianStylePotion.INCISION.get())) {
            evt.setAmount(evt.getAmount() * 1.6f);
        }
    }

    @Override
    public void applyEffectTick(@Nonnull LivingEntity entityLivingBaseIn, int amplifier) {
        // 客户端也会跑 applyEffectTick；客户端走到致死，Player.die 掉落时 getServer() 为 null 会崩
        if (entityLivingBaseIn.level().isClientSide) {
            return;
        }

        // 回溯无敌期间不掉血：直扣血量拦不到，致死那一击的 10 倍最大生命还会被算进储存伤害
        if (!EnchantmentTimeReversal.isReversing(entityLivingBaseIn)) {
            float damage = entityLivingBaseIn.getMaxHealth() * 0.125f / 20;

            if (entityLivingBaseIn.getHealth() - damage * 2 > 0) {
                // 直扣血量不走 hurt()：每秒 20 次走伤害管线，受击类附魔也会跟着各触发 20 次
                entityLivingBaseIn.setHealth(entityLivingBaseIn.getHealth() - damage);
            } else {
                // 致死这一下走 hurt()，不死图腾和免死类附魔才有机会生效。
                // 有免死手段的这一下死不了，每刻重来就是每刻走一遍完整的受伤事件链，所以没打死就隔几刻再试
                int retryInterval = ConfigLoader.incisionLethalRetryInterval;
                long now = entityLivingBaseIn.level().getGameTime();
                if (retryInterval > 1) {
                    Long retryAt = LETHAL_RETRY_AT.get(entityLivingBaseIn);
                    // 上界防游戏时间被改小、间隔被调小后一直不试
                    if (retryAt != null && now < retryAt && retryAt - now <= retryInterval) {
                        return;
                    }
                }
                entityLivingBaseIn.hurt(
                        NewDamageSource.hemorrhage(entityLivingBaseIn.level()),
                        entityLivingBaseIn.getMaxHealth() * LETHAL_DAMAGE_MULTIPLIER
                );
                if (retryInterval > 1 && entityLivingBaseIn.isAlive()) {
                    LETHAL_RETRY_AT.put(entityLivingBaseIn, now + retryInterval);
                } else {
                    LETHAL_RETRY_AT.remove(entityLivingBaseIn);
                }
                return;
            }
        }

        // 按世界游戏刻取模，不用每个实体各记一份计数
        if (entityLivingBaseIn.level().getGameTime() % SPEED_DECAY_INTERVAL_TICKS != 0) {
            return;
        }

        AttributeInstance attributeInstance = entityLivingBaseIn.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attributeInstance == null) {
            return;
        }

        AttributeModifier modifier = attributeInstance.getModifier(ID);
        if (modifier != null) {
            double currentBonus = modifier.getAmount();
            if (currentBonus > SPEED_DECAY_FLOOR) {
                attributeInstance.removeModifier(ID);
                double newBonus = Math.max(currentBonus - SPEED_DECAY_PER_STEP, SPEED_DECAY_FLOOR);
                attributeInstance.addTransientModifier(
                        new AttributeModifier(ID, NAME, newBonus, AttributeModifier.Operation.MULTIPLY_TOTAL));
            }
        }
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return true;
    }
}
