package pers.roinflam.carianstyle.network;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.carianstyle.visual.client.CombatArtEffectManager;


// 不复用 AoeEffectPacket：刀光要朝向，那边只有坐标；那边分发的 default 走 drawGeneric，加类型会多画一圈通用环，这边的 default 是空的，不认识的类型静默跳过。
// 类型用 writeByte 写，新类型只能在末尾追加；11 / 13 / 15 / 16 是删掉的演出留下的空号，所以 decode 只校验范围、不校验是否已定义。
// decode 挡 radius、yaw 的 NaN 和巨大值：NaN 会让整条弧的顶点作废，特效偶尔整个不出现，从现象查不到是包里的一个 float。
// 血刃、黄金律法这类每次攻击都可能触发，服务端别在每次伤害事件里无条件发包。
public class CombatArtEffectPacket {

    // 要和客户端 CombatArtEffectManager / 各渲染器的分发一一对应

    public static final int TYPE_IAI_SLASH = 0;

    public static final int TYPE_SPIN_SLASH = 1;

    public static final int TYPE_PRAYER_STRIKE = 2;

    // 每段攻击各发一个包，多道刀光自然错相叠成连斩，所以包里不带段数
    public static final int TYPE_WATERFOWL_FLURRY = 3;

    public static final int TYPE_INDOMITABLE = 4;

    // 位置取目标、朝向取攻击者
    public static final int TYPE_LION_CLAW = 5;

    // 位置取目标、朝向取攻击者
    public static final int TYPE_DOUBLE_SLASH = 6;

    // 位置取目标、朝向取攻击者
    public static final int TYPE_LUNGE_UP = 7;

    // 时长对齐附魔里 setData(..., 10) 的 10 刻反击窗口，准星收到零就是窗口关闭的时候
    public static final int TYPE_PARRY_WINDOW = 8;

    public static final int TYPE_SHIELD_BASH = 9;

    // 11 / 13 / 15 / 16 是删掉的演出留下的空号，后面的不往前挪：
    // 重编号后新旧版本混用，会把一种特效当成另一种播。

    // 画在自己身上：自伤换伤，扣了血得让人看见。
    // 图元都压在 0.65 格以下：第一人称相机在胸口高度，立到胸口会糊住准星。
    public static final int TYPE_BLOOD_BLADE = 10;

    // 石头不能加光晕：反差就是笑点，一加光效就成了石属性法术弹。
    // 位置取受击者、朝向取攻击者。
    public static final int TYPE_WAVE_STONE = 12;

    // 只在免疫真正生效时发；常驻的增减伤没有触发点，加视觉就成了一直在闪
    public static final int TYPE_GOLDEN_LAW = 14;

    // 爆环画在目标高度、不贴地：对空射击就是在空中把它打下来，环落到地上就不成立了。
    // 位置取目标、朝向取射手。
    public static final int TYPE_SKY_SHOT = 17;

    // 位置取目标、朝向取射手。
    // 12 格内受伤加重的代价是持续状态，由 HardArrowRangeRenderer 画，不走这个包。
    public static final int TYPE_HARD_ARROW = 18;

    private final int type;
    private final double x;
    private final double y;
    private final double z;
    private final float radius;
    // getYRot() 口径的度数
    private final float yaw;

    // 比现有最大类型留了余量，以后追加演出不用跟着改这里
    private static final int MAX_TYPE = 63;

    // 最大的战技弧带也就个位数格，客户端渲染裁剪距离才 48 格
    private static final float MAX_RADIUS = 64.0F;

    public CombatArtEffectPacket(int type, double x, double y, double z, float radius, float yaw) {
        this.type = type;
        this.x = x;
        this.y = y;
        this.z = z;
        this.radius = radius;
        this.yaw = yaw;
    }

    public int getType() {
        return type;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public double getZ() {
        return z;
    }

    public float getRadius() {
        return radius;
    }

    public float getYaw() {
        return yaw;
    }

    public static void encode(CombatArtEffectPacket packet, FriendlyByteBuf buf) {
        buf.writeByte(packet.type);
        buf.writeDouble(packet.x);
        buf.writeDouble(packet.y);
        buf.writeDouble(packet.z);
        buf.writeFloat(packet.radius);
        buf.writeFloat(packet.yaw);
    }

    public static CombatArtEffectPacket decode(FriendlyByteBuf buf) {
        int type = buf.readByte();
        if (type < 0 || type > MAX_TYPE) {
            throw new IllegalArgumentException("CombatArtEffectPacket 的效果类型非法：" + type);
        }

        double x = PacketGuard.sanitizeCoordinate(buf.readDouble());
        double y = PacketGuard.sanitizeCoordinate(buf.readDouble());
        double z = PacketGuard.sanitizeCoordinate(buf.readDouble());

        // NaN / 无穷时回退到 1 格：画个小的，比不画容易发现
        float radius = PacketGuard.sanitize(buf.readFloat(), 0.0F, MAX_RADIUS, 1.0F);

        // yaw 只进三角函数，挡掉 NaN / 无穷就够了
        float yaw = PacketGuard.sanitize(buf.readFloat(), -360.0F, 360.0F, 0.0F);

        return new CombatArtEffectPacket(type, x, y, z, radius, yaw);
    }

    // CombatArtEffectManager.spawn 不引用客户端专有的渲染类，两端都能加载，不用 DistExecutor 包
    public static void handle(CombatArtEffectPacket packet) {
        CombatArtEffectManager.spawn(packet.type, packet.x, packet.y, packet.z,
                packet.radius, packet.yaw);
    }
}
