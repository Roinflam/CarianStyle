package pers.roinflam.carianstyle.event;

import net.minecraft.world.entity.player.Player;

// 嵌套类照 NeoForge 的写法，监听不用改；先后同 NeoForge：登录 Join → LoggedIn，下线 LoggedOut → Leave，
// 死亡重生 Leave → Clone → Join → Respawn；切维度 Leave → Join → ChangedDimension
public abstract class PlayerEvent extends LivingEvent {

    @Override
    public abstract Player getEntity();

    // placeNewPlayer 最后发
    public abstract static class PlayerLoggedInEvent extends PlayerEvent {
    }

    // PlayerList#remove 第一行发，在存盘之前
    public abstract static class PlayerLoggedOutEvent extends PlayerEvent {
    }

    // PlayerList#respawn 最后发
    public abstract static class PlayerRespawnEvent extends PlayerEvent {

        public abstract boolean isEndConquered();
    }

    // Fabric 侧比 NeoForge 早：在维度切换触发器之后、能力 / 药水效果这些包之前发；
    // 以后有监听要求客户端已收到效果包，Fabric 侧的发出点要挪到 changeDimension 返回处
    public abstract static class PlayerChangedDimensionEvent extends PlayerEvent {
    }

    // getEntity() 是新对象
    public abstract static class Clone extends PlayerEvent {

        public abstract Player getOriginal();

        public abstract boolean isWasDeath();
    }
}
