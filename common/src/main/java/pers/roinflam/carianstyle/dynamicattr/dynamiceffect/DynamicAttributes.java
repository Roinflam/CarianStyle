package pers.roinflam.carianstyle.dynamicattr.dynamiceffect;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import pers.roinflam.carianstyle.dynamicattr.ClientSyncAttribute;
import pers.roinflam.carianstyle.dynamicattr.ClientSyncEffectHelper;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttribute;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeInstance;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeManager;
import pers.roinflam.carianstyle.network.HowlShabririSyncHelper;
import pers.roinflam.carianstyle.network.StealthHitboxSyncHelper;
import pers.roinflam.carianstyle.utils.util.EntityLivingUtil;

import javax.annotation.Nullable;
import java.util.List;
import pers.roinflam.carianstyle.event.LivingTickEvent;

public class DynamicAttributes {

    // 目标锁定已在 LivingChangeTargetEvent 上拦掉，这里只清进隐身前就锁定的那批，0.5 秒一次够了
    private static final int STEALTH_AGGRO_CLEAR_INTERVAL = 10;

    private static final double STEALTH_CLEAR_AGGRO_RANGE = 32.0;

    public static final DynamicAttribute ATTACK_BOOST = new DynamicAttribute("carianstyle_attack_boost")
            .addModifier(Attributes.ATTACK_DAMAGE, 0.01, AttributeModifier.Operation.MULTIPLY_TOTAL)
            .addModifier(Attributes.ATTACK_SPEED, 0.02, AttributeModifier.Operation.MULTIPLY_TOTAL);

    public static final DynamicAttribute SPEED_BOOST = new DynamicAttribute("carianstyle_speed_boost")
            .addModifier(Attributes.MOVEMENT_SPEED, 0.01, AttributeModifier.Operation.MULTIPLY_TOTAL);

    // 和 SPEED_BOOST 分开：碎步的等级跟着血量往下降，要摘掉旧等级，共用一个属性会把群星律法那份一起摘掉
    public static final DynamicAttribute QUICKSTEP_SPEED = new DynamicAttribute("carianstyle_quickstep_speed")
            .addModifier(Attributes.MOVEMENT_SPEED, 0.01, AttributeModifier.Operation.MULTIPLY_TOTAL);

    public static final DynamicAttribute DRAGONCREST_GREATSHIELD = new DynamicAttribute("carianstyle_dragoncrest_greatshield")
            .addModifier(Attributes.ARMOR, 0.075, AttributeModifier.Operation.MULTIPLY_TOTAL)
            .addModifier(Attributes.ARMOR_TOUGHNESS, 0.075, AttributeModifier.Operation.MULTIPLY_TOTAL)
            .addModifier(Attributes.MOVEMENT_SPEED, -0.01, AttributeModifier.Operation.MULTIPLY_TOTAL)
            .addModifier(Attributes.FLYING_SPEED, -0.01, AttributeModifier.Operation.MULTIPLY_TOTAL);

    // 击退抗性用加法：玩家默认是 0，按比例乘等于没有。
    // 跳跃在客户端发起，所以要用序列号 20 同步过去，由 ClientSyncCragbladeJumpLock 拦
    public static final DynamicAttribute CRAGBLADE = new DynamicAttribute("carianstyle_cragblade")
            .addModifier(Attributes.ATTACK_DAMAGE, 0.1, AttributeModifier.Operation.MULTIPLY_TOTAL)
            .addModifier(Attributes.KNOCKBACK_RESISTANCE, 0.1, AttributeModifier.Operation.ADDITION)
            .addModifier(Attributes.ARMOR, 0.1, AttributeModifier.Operation.MULTIPLY_TOTAL)
            .addModifier(Attributes.ARMOR_TOUGHNESS, 0.1, AttributeModifier.Operation.MULTIPLY_TOTAL)
            .onTick(context -> EntityLivingUtil.setJumped(context.getEntity()))
            .setTickInterval(1);

    // 命定之死、死亡之刃共用这一个效果：同一目标只挂一份，比例大的顶掉小的、相同只刷新时长，两者不会叠成双倍
    public static final DynamicAttribute DOOMED_DEATH = new DynamicAttribute("carianstyle_doomed_death")
            .addModifier(Attributes.MAX_HEALTH, AttributeModifier.Operation.MULTIPLY_TOTAL,
                    amplifier -> -(amplifier + 1) / 1000.0D);

    @Nullable
    public static DynamicAttributeInstance doomedDeath(int durationTicks, double reduction) {
        int permille = (int) Math.round(Math.min(reduction, 0.9D) * 1000.0D);
        if (permille <= 0) {
            return null;
        }
        return DOOMED_DEATH.createInstance(durationTicks, permille - 1);
    }

    public static final DynamicAttribute HOWL_SHABRIRI = new DynamicAttribute("carianstyle_howl_shabriri")
            .addModifier(Attributes.ARMOR, -0.15, AttributeModifier.Operation.MULTIPLY_TOTAL)
            .addModifier(Attributes.ARMOR_TOUGHNESS, -0.15, AttributeModifier.Operation.MULTIPLY_TOTAL);

    // 隐藏模型由客户端静态订阅的 ClientSyncStealthRenderer 查序列号 4；挂在事件处理器上的话，独立服务端的客户端根本没注册。
    // onTick 顺带对一次 hideStealthHitbox，热重载配置对正在隐身的玩家也生效
    public static final DynamicAttribute STEALTH = new DynamicAttribute("carianstyle_stealth")
            .onTick(context -> {
                clearNearbyAggroTowards(context.getEntity());
                StealthHitboxSyncHelper.sync(context.getEntity());
            })
            .setTickInterval(STEALTH_AGGRO_CLEAR_INTERVAL);

    public static final DynamicAttribute DOOMED_DEATH_BURNING = new DynamicAttribute("carianstyle_doomed_death_burning");

    public static final DynamicAttribute DESTRUCTION_FIRE_BURNING = new DynamicAttribute("carianstyle_destruction_fire_burning");

    public static final DynamicAttribute EPILEPSY_FIRE_BURNING = new DynamicAttribute("carianstyle_epilepsy_fire_burning");

    static {
        ClientSyncAttribute.register(DOOMED_DEATH_BURNING, 1);
        ClientSyncAttribute.register(DESTRUCTION_FIRE_BURNING, 2);
        ClientSyncAttribute.register(EPILEPSY_FIRE_BURNING, 3);

        ClientSyncAttribute.register(STEALTH, 4);

        // 岩石剑：客户端要知道自己跳不了
        ClientSyncAttribute.register(CRAGBLADE, 20);

        DOOMED_DEATH_BURNING
                .onApplied(ClientSyncEffectHelper::onAttributeApplied)
                .onRemoved(ClientSyncEffectHelper::onAttributeRemoved);

        DESTRUCTION_FIRE_BURNING
                .onApplied(ClientSyncEffectHelper::onAttributeApplied)
                .onRemoved(ClientSyncEffectHelper::onAttributeRemoved);

        EPILEPSY_FIRE_BURNING
                .onApplied(ClientSyncEffectHelper::onAttributeApplied)
                .onRemoved(ClientSyncEffectHelper::onAttributeRemoved);

        CRAGBLADE
                .onApplied(ClientSyncEffectHelper::onAttributeApplied)
                .onRemoved(ClientSyncEffectHelper::onAttributeRemoved);

        // 回调是单槽的（后设的覆盖先设的），碰撞箱屏蔽只能和序列号 4 的同步写在同一个回调里
        STEALTH
                .onApplied((entity, attribute) -> {
                    ClientSyncEffectHelper.onAttributeApplied(entity, attribute);
                    StealthHitboxSyncHelper.sync(entity);
                })
                .onRemoved((entity, attribute) -> {
                    ClientSyncEffectHelper.onAttributeRemoved(entity, attribute);
                    StealthHitboxSyncHelper.clear(entity);
                });

        // 嘶吼要同步第几层，ClientSyncAttribute 一个属性一个序列号只能表达有没有，所以走 HowlShabririSyncHelper 一层一个序列号（13~18）。
        // 挂在属性回调上而不放附魔类：叠层、覆盖、过期、死亡 clearAll 都走这两个回调，附魔类里只有施加一处
        HOWL_SHABRIRI
                .onApplied(HowlShabririSyncHelper::onApplied)
                .onRemoved(HowlShabririSyncHelper::onRemoved);
    }

    private static void clearNearbyAggroTowards(LivingEntity target) {
        if (target.level().isClientSide()) {
            return;
        }

        AABB searchBox = new AABB(
                target.getX() - STEALTH_CLEAR_AGGRO_RANGE,
                target.getY() - STEALTH_CLEAR_AGGRO_RANGE,
                target.getZ() - STEALTH_CLEAR_AGGRO_RANGE,
                target.getX() + STEALTH_CLEAR_AGGRO_RANGE,
                target.getY() + STEALTH_CLEAR_AGGRO_RANGE,
                target.getZ() + STEALTH_CLEAR_AGGRO_RANGE
        );

        List<Mob> nearbyMobs = target.level().getEntitiesOfClass(
                Mob.class,
                searchBox,
                mob -> mob.getTarget() != null && mob.getTarget().equals(target)
        );

        for (Mob mob : nearbyMobs) {
            mob.setTarget(null);
        }
    }
}
