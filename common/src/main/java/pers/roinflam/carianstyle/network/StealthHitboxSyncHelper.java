package pers.roinflam.carianstyle.network;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import pers.roinflam.carianstyle.config.ConfigLoader;

import javax.annotation.Nonnull;

// 本模组的隐身不设原版隐身标志，F3+B 的碰撞箱由 EntityRenderDispatcher 在实体渲染之后单独画、只看 isInvisible()，不屏蔽的话按一下就能看穿隐身。
// 不设原版标志：药水效果一增删 updateInvisibilityStatus 就把它冲掉，它还影响 getVisibilityPercent 的索敌距离。
// 开关由服务端逐实体决定、单独占一个序列号，不用另加下发配置的包、不用升协议版本，客户端本地配置也影响不了。
// 只对玩家：模型隐藏只挂在 RenderPlayerEvent 上，怪物隐身时模型照常可见。
public final class StealthHitboxSyncHelper {

    // 不能和别的同步重号：1~12 已占，13~18 是嘶吼层数
    public static final int STEALTH_HITBOX_SERIAL = 19;

    private StealthHitboxSyncHelper() {
    }

    // 状态没变时不发包；STEALTH 的 onTick 每 10 刻调一次，热重载配置后半秒内跟上
    public static void sync(@Nonnull LivingEntity entity) {
        if (entity.level().isClientSide) {
            return;
        }
        if (ConfigLoader.hideStealthHitbox && entity instanceof Player) {
            ClientSyncEffectManager.addEntity(entity, STEALTH_HITBOX_SERIAL);
        } else {
            ClientSyncEffectManager.removeEntity(entity, STEALTH_HITBOX_SERIAL);
        }
    }

    // 不看开关：隐身中途关掉开关也不会残留
    public static void clear(@Nonnull LivingEntity entity) {
        if (entity.level().isClientSide) {
            return;
        }
        ClientSyncEffectManager.removeEntity(entity, STEALTH_HITBOX_SERIAL);
    }
}
