package pers.roinflam.carianstyle.bus;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// 方法要 public、只有一个 Event 子类的参数（父类上的监听也收得到子类事件）；
// register(Class) 登记的要 static，register(Object) 登记的要是实例方法，和 NeoForge 总线一样。
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface SubscribeEvent {

    EventPriority priority() default EventPriority.NORMAL;

    boolean receiveCanceled() default false;

    // 平台总线上同一档本模组各监听的先后由加载器遍历类的顺序决定，没有保证；排序值加登记先后让两个平台一致。
    // 只有确实依赖先后的监听才设。
    int order() default 0;
}
