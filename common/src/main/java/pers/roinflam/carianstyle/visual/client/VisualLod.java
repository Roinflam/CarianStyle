package pers.roinflam.carianstyle.visual.client;


// 拥挤度用上一帧的计数：本帧总数要等所有渲染器跑完才知道，第一个渲染器开画就要用；突然冒出一堆特效的那一帧不降级，下一帧才跟上。
// 元素参数都由 seedFor(entityId, index) 定，降级只少画尾部几个，留下的位置不变，所以不会闪。
public final class VisualLod {

    public static final double FULL_DETAIL_RANGE = 12.0;

    public static final double MIN_DETAIL_RANGE = 40.0;

    public static final float MIN_DETAIL = 0.30f;

    private static final double FULL_DETAIL_SQR = FULL_DETAIL_RANGE * FULL_DETAIL_RANGE;
    private static final double MIN_DETAIL_SQR = MIN_DETAIL_RANGE * MIN_DETAIL_RANGE;

    public static final int CROWD_FREE = 6;

    public static final int CROWD_HEAVY = 24;

    public static final float CROWD_MIN = 0.45f;

    // 拥挤降级按同屏总量一刀切，不设保底的话混战里贴脸的目标也会压到 CROWD_MIN，血滴从 26 颗砍到 12 颗，这个距离看得出来
    public static final float NEAR_FLOOR = 0.70f;

    private static int currentFrameInstances = 0;

    private static int previousFrameInstances = 0;

    private static float crowdFactor = 1f;

    // beginFrame() 挂在 AFTER_TRANSLUCENT_BLOCKS，实体和手持物品的渲染在它之前（ShieldWardRenderer 经 Mixin 从 ItemInHandLayer 调进来），
    // 直接 countInstance() 会被同一帧稍后的复位清掉。所以单开一个计数，在 beginFrame() 里和上一帧的批次计数相加再复位；差半帧，拥挤度本来就是估算，看不出来。
    private static int earlyFrameInstances = 0;

    private VisualLod() {
    }

    static void beginFrame() {
        previousFrameInstances = currentFrameInstances + earlyFrameInstances;
        crowdFactor = crowdFactorFor(previousFrameInstances);
        currentFrameInstances = 0;
        earlyFrameInstances = 0;
    }

    public static void countInstance() {
        currentFrameInstances++;
    }

    // 给共享批次开启之前就画的渲染器用（目前只有 ShieldWardRenderer），批次内的用 countInstance()
    public static void countInstanceEarly() {
        earlyFrameInstances++;
    }

    public static float detail(double distSqr) {
        float result = distanceFactor(distSqr) * crowdFactor;
        if (distSqr <= FULL_DETAIL_SQR && result < NEAR_FLOOR) {
            return NEAR_FLOOR;
        }
        return result;
    }

    public static float distanceFactor(double distSqr) {
        if (distSqr <= FULL_DETAIL_SQR) {
            return 1f;
        }
        if (distSqr >= MIN_DETAIL_SQR) {
            return MIN_DETAIL;
        }
        // 在实际距离（而非平方距离）上做线性插值，衰减手感更均匀
        double dist = Math.sqrt(distSqr);
        float t = (float) ((dist - FULL_DETAIL_RANGE) / (MIN_DETAIL_RANGE - FULL_DETAIL_RANGE));
        return 1f + (MIN_DETAIL - 1f) * t;
    }

    public static float crowdFactorFor(int instances) {
        if (instances <= CROWD_FREE) {
            return 1f;
        }
        if (instances >= CROWD_HEAVY) {
            return CROWD_MIN;
        }
        float t = (float) (instances - CROWD_FREE) / (float) (CROWD_HEAVY - CROWD_FREE);
        return 1f + (CROWD_MIN - 1f) * t;
    }

    public static int scale(int baseCount, float detail) {
        if (baseCount <= 1 || detail >= 1f) {
            return baseCount;
        }
        int n = Math.round(baseCount * detail);
        return n < 1 ? 1 : n;
    }

    // 分段数低于 6 圆就看得出是多边形，所以单独给下限，不能直接用 scale
    public static int scaleSegments(int baseSegments, int minSegments, float detail) {
        if (detail >= 1f || baseSegments <= minSegments) {
            return baseSegments;
        }
        int n = Math.round(baseSegments * detail);
        return n < minSegments ? minSegments : n;
    }

    public static boolean keepLayer(float detail, float threshold) {
        return detail >= threshold;
    }

    public static int lastFrameInstances() {
        return previousFrameInstances;
    }

    public static float currentCrowdFactor() {
        return crowdFactor;
    }
}
