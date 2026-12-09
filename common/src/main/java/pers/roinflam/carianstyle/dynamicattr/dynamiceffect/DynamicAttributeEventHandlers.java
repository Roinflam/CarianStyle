package pers.roinflam.carianstyle.dynamicattr.dynamiceffect;

import net.minecraft.world.entity.LivingEntity;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeManager;
import pers.roinflam.carianstyle.event.LivingChangeTargetEvent;
import pers.roinflam.carianstyle.event.LivingHealEvent;

// 常驻静态监听，直接查事件里的实体身上有没有效果，没有就马上返回；一个实体一种效果只有一份，不用按实体登记处理器。
// 三个监听都设最大 order，排在本模组同档监听最后：治疗的两个乘法要连同档加上去的部分（翠绿乌龟）一起打折；
// 隐身的取消要等同档别的监听（睡眠）看过再做，不然它们因为事件已取消不再执行。
// 嚎叫和癫火同时在身上时固定癫火在前、嚎叫在后，浮点结果最多差最后一位。
@EventBusSubscriber
public final class DynamicAttributeEventHandlers {

    private DynamicAttributeEventHandlers() {
    }

    @SubscribeEvent(priority = EventPriority.LOW, order = Integer.MAX_VALUE)
    public static void onEpilepsyFireHeal(LivingHealEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) return;

        if (DynamicAttributeManager.has(entity, DynamicAttributes.EPILEPSY_FIRE_BURNING)) {
            event.setAmount(event.getAmount() * 0.1f);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW, order = Integer.MAX_VALUE)
    public static void onHowlShabririHeal(LivingHealEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) return;

        int level = DynamicAttributeManager.getAmplifier(entity, DynamicAttributes.HOWL_SHABRIRI);
        if (level < 0) return;

        float reduction = (level + 1) * 0.1f;
        event.setAmount(event.getAmount() * (1 - reduction));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, order = Integer.MAX_VALUE)
    public static void onStealthChangeTarget(LivingChangeTargetEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target == null) return;

        if (DynamicAttributeManager.has(target, DynamicAttributes.STEALTH)) {
            event.setCanceled(true);
        }
    }
}
