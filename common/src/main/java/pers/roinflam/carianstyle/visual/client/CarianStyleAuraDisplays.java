package pers.roinflam.carianstyle.visual.client;


// 要在客户端初始化时调一次 init()。
// 护甲常驻的光环只统计 4 件护甲槽，不然护甲拿在手上也会显示；圣域是盾牌附魔，走任意槽加举盾判定。
// 重力的计时重力场要读服务端的剩余冷却，客户端没有，暂不接；艾奥尼亚只给自己叠效果，没有范围，不算光环。
public final class CarianStyleAuraDisplays {

    public static final int TERRA_MAGICA = 1;
    public static final int TOPPS_STAND = 2;
    public static final int REGRESSIVE_PRINCIPLE = 3;
    public static final int HOLY_GROUND = 4;

    private static final int COLOR_TERRA_MAGICA = 0x33D9C4;
    private static final int COLOR_TOPPS_STAND = 0x3D7BFF;
    private static final int COLOR_REGRESSIVE = 0xE85CC0;
    private static final int COLOR_HOLY_GROUND = 0xFFC23A;

    // 和回归性原理附魔里的 Math.min(totalLevel*3, 8) 保持一致
    private static final double REGRESSIVE_MAX_RADIUS = 8.0;

    private static boolean initialized = false;

    private CarianStyleAuraDisplays() {
    }

    public static void init() {
        if (initialized) {
            return;
        }
        initialized = true;

        AuraDisplayRegistry.register(TERRA_MAGICA, COLOR_TERRA_MAGICA, AuraDisplayRegistry.AuraShape.CIRCLE,
                AuraDisplayRegistry.fixedArmor("realm_of_magic", 6.0));

        AuraDisplayRegistry.register(TOPPS_STAND, COLOR_TOPPS_STAND, AuraDisplayRegistry.AuraShape.CIRCLE,
                AuraDisplayRegistry.fixedArmor("topps_stand", 6.0));

        AuraDisplayRegistry.register(REGRESSIVE_PRINCIPLE, COLOR_REGRESSIVE, AuraDisplayRegistry.AuraShape.CIRCLE,
                AuraDisplayRegistry.scaledArmorSum("regressive_principle",
                        level -> Math.min(level * 3.0, REGRESSIVE_MAX_RADIUS)));

        AuraDisplayRegistry.register(HOLY_GROUND, COLOR_HOLY_GROUND, AuraDisplayRegistry.AuraShape.CIRCLE,
                AuraDisplayRegistry.blocking("holy_ground", 16.0));
    }
}
