package pers.roinflam.carianstyle.visual.effect;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.network.CombatArtEffectPacket;
import pers.roinflam.carianstyle.network.VisualNetwork;

// 条件型的只在条件命中的那个分支里调：goldenLaw 在免疫真生效、取消伤害那一行旁边，waveStone 在魔法伤害判定通过后，skyShot 在高度差判定通过后；没命中也发包，演出就在骗人。
// waveStone、skyShot、hardArrow 的三参重载位置取受击者、朝向取攻击者。
// 锚在自己身上的演出（bloodBlade、goldenLaw）图元全压在 0.65 格以下，再高第一人称会糊住准星；以后加自身锚定的也守这条。
// 每次攻击都可能触发的几个，客户端的同位置合并只是兜底，服务端包量没省，人多时在附魔侧按玩家节流（照 CarianStyleEffects.shouldEmitRedLightning）。
public final class CarianStyleCombatArtEffects {

    private static final double BROADCAST_RANGE = 48.0;

    // 居合只打单个目标，不是 AOE，这个半径只管刀光大小
    private static final float IAI_RADIUS = 4.0f;

    // 和附魔实际 AOE 半径 3.0 一致，刀光扫到哪就打到哪；这个类里只有它和判定挂钩，改之前先看附魔那边
    private static final float SPIN_RADIUS = 3.0f;

    private static final float PRAYER_RADIUS = 3.5f;

    private static final float WATERFOWL_RADIUS = 3.6f;

    private static final float INDOMITABLE_RADIUS = 2.4f;

    private static final float LION_CLAW_RADIUS = 2.4f;

    private static final float DOUBLE_SLASH_RADIUS = 2.5f;

    private static final float LUNGE_UP_RADIUS = 2.8f;

    // 给持有者自己看的提示，做大了会挡住要反击的目标
    private static final float PARRY_RADIUS = 1.9f;

    private static final float SHIELD_BASH_RADIUS = 3.4f;

    private static final float WATERFOWL_YAW_STEP = 22f;

    // 下面几个都不是 AOE，半径只管视觉；它们每次攻击都可能出现，比低频的概率触发战技小一圈，贴地的图形整圈露在视野里，看着比同尺寸竖着的大。
    // 下限 1.7：再小十格外就认不出形状

    // 溅射线最远到 1.15 倍半径，约 2.1 格，罩住脚下一圈又不铺到别人身上
    private static final float BLOOD_BLADE_RADIUS = 1.8f;

    // 近战时目标就在两格外，弧带大了会横跨整个视野；抡的分量靠弧带粗细表达，不靠尺寸
    private static final float WAVE_STONE_RADIUS = 1.9f;

    // 碑文长边是半径 × 0.92 × 2，取 1.7 约 3 格，和人形比例像脚下一块碑；再大就像铺了块地毯
    private static final float GOLDEN_LAW_RADIUS = 1.7f;

    // 爆环还要乘 1.35，实际约 3.2 格；演出在十几格外的高空，收太小就看不见了。
    // 要缩就削尖刺、光柱、箭光起点这些往外伸的部分，别削爆环
    private static final float SKY_SHOT_RADIUS = 2.4f;

    private static final float HARD_ARROW_RADIUS = 1.8f;

    // 到这个比例就封顶，不然秒杀小怪会炸出半屏。
    // 按最大生命不按当前生命：补刀一只残血的鸡不该放满档
    private static final float HARD_ARROW_FULL_DAMAGE_RATIO = 0.5f;

    // 不往 0 缩：再轻的一箭也得看得见，缩到看不清跟丢帧一样
    private static final float HARD_ARROW_MIN_SCALE = 1f / 3f;

    private CarianStyleCombatArtEffects() {
    }

    public static void iaiSlash(ServerLevel level, LivingEntity holder) {
        send(level, CombatArtEffectPacket.TYPE_IAI_SLASH,
                holder.getX(), holder.getY(), holder.getZ(), IAI_RADIUS, holder.getYRot());
    }

    public static void iaiSlash(ServerLevel level, double x, double y, double z, float yaw, float radius) {
        send(level, CombatArtEffectPacket.TYPE_IAI_SLASH, x, y, z, radius, yaw);
    }

    public static void spinSlash(ServerLevel level, LivingEntity holder) {
        send(level, CombatArtEffectPacket.TYPE_SPIN_SLASH,
                holder.getX(), holder.getY(), holder.getZ(), SPIN_RADIUS, holder.getYRot());
    }

    // 附魔的 AOE 半径改了，要把新半径传进来，视觉和判定得对得上
    public static void spinSlash(ServerLevel level, double x, double y, double z, float yaw, float radius) {
        send(level, CombatArtEffectPacket.TYPE_SPIN_SLASH, x, y, z, radius, yaw);
    }

    public static void prayerStrike(ServerLevel level, LivingEntity holder) {
        send(level, CombatArtEffectPacket.TYPE_PRAYER_STRIKE,
                holder.getX(), holder.getY(), holder.getZ(), PRAYER_RADIUS, holder.getYRot());
    }

    public static void prayerStrike(ServerLevel level, double x, double y, double z, float yaw, float radius) {
        send(level, CombatArtEffectPacket.TYPE_PRAYER_STRIKE, x, y, z, radius, yaw);
    }

    // 一次攻击里每段调一次，segmentIndex 从 0 起，奇偶决定这一段往哪边交叉
    public static void waterfowlFlurry(ServerLevel level, LivingEntity holder, int segmentIndex) {
        float offset = ((segmentIndex & 1) == 0) ? -WATERFOWL_YAW_STEP : WATERFOWL_YAW_STEP;
        send(level, CombatArtEffectPacket.TYPE_WATERFOWL_FLURRY,
                holder.getX(), holder.getY(), holder.getZ(),
                WATERFOWL_RADIUS, holder.getYRot() + offset);
    }

    public static void waterfowlFlurry(ServerLevel level, double x, double y, double z,
                                       float yaw, float radius) {
        send(level, CombatArtEffectPacket.TYPE_WATERFOWL_FLURRY, x, y, z, radius, yaw);
    }

    // 只在免疫真正生效时调，概率没中别调
    public static void indomitable(ServerLevel level, LivingEntity holder) {
        send(level, CombatArtEffectPacket.TYPE_INDOMITABLE,
                holder.getX(), holder.getY(), holder.getZ(),
                INDOMITABLE_RADIUS, holder.getYRot());
    }

    public static void indomitable(ServerLevel level, double x, double y, double z,
                                   float yaw, float radius) {
        send(level, CombatArtEffectPacket.TYPE_INDOMITABLE, x, y, z, radius, yaw);
    }

    public static void lionClaw(ServerLevel level, LivingEntity attacker, LivingEntity victim) {
        send(level, CombatArtEffectPacket.TYPE_LION_CLAW,
                victim.getX(), victim.getY(), victim.getZ(),
                LION_CLAW_RADIUS, attacker.getYRot());
    }

    public static void lionClaw(ServerLevel level, double x, double y, double z,
                                float yaw, float radius) {
        send(level, CombatArtEffectPacket.TYPE_LION_CLAW, x, y, z, radius, yaw);
    }

    public static void doubleSlash(ServerLevel level, LivingEntity attacker, LivingEntity victim) {
        send(level, CombatArtEffectPacket.TYPE_DOUBLE_SLASH,
                victim.getX(), victim.getY(), victim.getZ(),
                DOUBLE_SLASH_RADIUS, attacker.getYRot());
    }

    public static void doubleSlash(ServerLevel level, double x, double y, double z,
                                   float yaw, float radius) {
        send(level, CombatArtEffectPacket.TYPE_DOUBLE_SLASH, x, y, z, radius, yaw);
    }

    public static void lungeUp(ServerLevel level, LivingEntity attacker, LivingEntity victim) {
        send(level, CombatArtEffectPacket.TYPE_LUNGE_UP,
                victim.getX(), victim.getY(), victim.getZ(),
                LUNGE_UP_RADIUS, attacker.getYRot());
    }

    public static void lungeUp(ServerLevel level, double x, double y, double z,
                               float yaw, float radius) {
        send(level, CombatArtEffectPacket.TYPE_LUNGE_UP, x, y, z, radius, yaw);
    }

    // 在架住攻击、写入反击加成时调，不是反击打出去时；客户端播 500ms，对齐附魔那边 10 tick 的有效期
    public static void parryWindow(ServerLevel level, LivingEntity holder) {
        send(level, CombatArtEffectPacket.TYPE_PARRY_WINDOW,
                holder.getX(), holder.getY(), holder.getZ(),
                PARRY_RADIUS, holder.getYRot());
    }

    public static void parryWindow(ServerLevel level, double x, double y, double z,
                                   float yaw, float radius) {
        send(level, CombatArtEffectPacket.TYPE_PARRY_WINDOW, x, y, z, radius, yaw);
    }

    // 铁傀儡、凋灵骷髅这类击退抗性 1.0，knockback 被吃掉是原版机制，看着没推动不是这里的问题
    public static void shieldBash(ServerLevel level, LivingEntity holder) {
        send(level, CombatArtEffectPacket.TYPE_SHIELD_BASH,
                holder.getX(), holder.getY(), holder.getZ(),
                SHIELD_BASH_RADIUS, holder.getYRot());
    }

    public static void shieldBash(ServerLevel level, double x, double y, double z,
                                  float yaw, float radius) {
        send(level, CombatArtEffectPacket.TYPE_SHIELD_BASH, x, y, z, radius, yaw);
    }

    // 在真正扣血那一行旁边调，别放在概率判定前。
    // 图元全压在 0.65 格以下：第一人称相机在胸口高度，锚在自己身上又立起来的东西会糊住准星
    public static void bloodBlade(ServerLevel level, LivingEntity holder) {
        send(level, CombatArtEffectPacket.TYPE_BLOOD_BLADE,
                holder.getX(), holder.getY(), holder.getZ(),
                BLOOD_BLADE_RADIUS, holder.getYRot());
    }

    public static void bloodBlade(ServerLevel level, double x, double y, double z,
                                  float yaw, float radius) {
        send(level, CombatArtEffectPacket.TYPE_BLOOD_BLADE, x, y, z, radius, yaw);
    }

    public static void waveStone(ServerLevel level, LivingEntity attacker, LivingEntity victim) {
        send(level, CombatArtEffectPacket.TYPE_WAVE_STONE,
                victim.getX(), victim.getY(), victim.getZ(),
                WAVE_STONE_RADIUS, attacker.getYRot());
    }

    public static void waveStone(ServerLevel level, double x, double y, double z,
                                 float yaw, float radius) {
        send(level, CombatArtEffectPacket.TYPE_WAVE_STONE, x, y, z, radius, yaw);
    }

    // 只在免疫真正生效、取消伤害那一行旁边调；常驻的增伤减伤不出演出，不然就是个一直在闪的噪音源。
    // 碑放倒铺在地上：立起来正挡第一人称视野正中，免疫又多半发生在被围殴的时候
    public static void goldenLaw(ServerLevel level, LivingEntity holder) {
        send(level, CombatArtEffectPacket.TYPE_GOLDEN_LAW,
                holder.getX(), holder.getY(), holder.getZ(),
                GOLDEN_LAW_RADIUS, holder.getYRot());
    }

    public static void goldenLaw(ServerLevel level, LivingEntity holder, Entity attacker) {
        send(level, CombatArtEffectPacket.TYPE_GOLDEN_LAW,
                holder.getX(), holder.getY(), holder.getZ(),
                GOLDEN_LAW_RADIUS, yawTowards(holder, attacker));
    }

    public static void goldenLaw(ServerLevel level, double x, double y, double z,
                                 float yaw, float radius) {
        send(level, CombatArtEffectPacket.TYPE_GOLDEN_LAW, x, y, z, radius, yaw);
    }

    // 只在高度差判定通过时调。
    // 爆环画在目标所在的高度，y 要传目标脚底（人在空中就是空中的高度），不是地面
    public static void skyShot(ServerLevel level, LivingEntity shooter, Entity victim) {
        send(level, CombatArtEffectPacket.TYPE_SKY_SHOT,
                victim.getX(), victim.getY(), victim.getZ(),
                SKY_SHOT_RADIUS, shooter.getYRot());
    }

    public static void skyShot(ServerLevel level, double x, double y, double z,
                               float yaw, float radius) {
        send(level, CombatArtEffectPacket.TYPE_SKY_SHOT, x, y, z, radius, yaw);
    }

    // 这个重载一直用满档尺寸，平常用带 damage 的重载，让大小跟着伤害走
    public static void hardArrow(ServerLevel level, LivingEntity shooter, Entity victim) {
        send(level, CombatArtEffectPacket.TYPE_HARD_ARROW,
                victim.getX(), victim.getY(), victim.getZ(),
                HARD_ARROW_RADIUS, shooter.getYRot());
    }

    // damage 在 ProjectileImpactEvent 阶段可以用 arrow.getBaseDamage() × 速度模长估，原版算箭伤就是这么算的。
    // 目标不是活体（矿车、盔甲架）时没法算占比，用满档
    public static void hardArrow(ServerLevel level, LivingEntity shooter, Entity victim, float damage) {
        send(level, CombatArtEffectPacket.TYPE_HARD_ARROW,
                victim.getX(), victim.getY(), victim.getZ(),
                HARD_ARROW_RADIUS * hardArrowScale(victim, damage), shooter.getYRot());
    }

    private static float hardArrowScale(Entity victim, float damage) {
        if (damage <= 0f || !(victim instanceof LivingEntity living)) {
            return 1f;
        }
        float maxHealth = living.getMaxHealth();
        if (maxHealth <= 0f) {
            return 1f;
        }
        float ratio = damage / maxHealth;
        if (ratio > HARD_ARROW_FULL_DAMAGE_RATIO) {
            ratio = HARD_ARROW_FULL_DAMAGE_RATIO;
        }
        float t = ratio / HARD_ARROW_FULL_DAMAGE_RATIO;
        return HARD_ARROW_MIN_SCALE + (1f - HARD_ARROW_MIN_SCALE) * t;
    }

    public static void hardArrow(ServerLevel level, double x, double y, double z,
                                 float yaw, float radius) {
        send(level, CombatArtEffectPacket.TYPE_HARD_ARROW, x, y, z, radius, yaw);
    }

    // yaw=0 朝 +Z、yaw=90 朝 -X，所以 yaw = -atan2(dx, dz)
    private static float yawTowards(LivingEntity from, Entity to) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        if (dx * dx + dz * dz < 1.0e-6) {
            return from.getYRot();
        }
        return (float) (-Math.toDegrees(Math.atan2(dx, dz)));
    }

    private static void send(ServerLevel level, int type,
                             double x, double y, double z, float radius, float yaw) {
        VisualNetwork.sendToNearby(level, x, y, z, BROADCAST_RANGE,
                new CombatArtEffectPacket(type, x, y, z, radius, yaw));
    }
}
