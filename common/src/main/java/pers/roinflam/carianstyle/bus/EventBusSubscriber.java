package pers.roinflam.carianstyle.bus;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// 运行期不扫注解，构建时生成订阅清单读的就是它和 side()。
// 仅客户端的订阅类只由客户端入口登记：Fabric 专用服上不加载这些类，取方法签名会碰到服务端没有的客户端类。
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface EventBusSubscriber {

    Side side() default Side.BOTH;

    enum Side {
        /** 双端都登记。监听参数不许是 {@code event.client} 包下的客户端事件，登记时检查。 */
        BOTH,
        CLIENT
    }
}
