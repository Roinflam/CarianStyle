package pers.roinflam.carianstyle.scan;

// 清单里按常量名原样写，改名会让旧清单读不出来，只许追加
public enum SubscriberSide {
    BOTH,
    /** 只在客户端登记：监听里用到客户端类，专用服上不能加载 */
    CLIENT
}
