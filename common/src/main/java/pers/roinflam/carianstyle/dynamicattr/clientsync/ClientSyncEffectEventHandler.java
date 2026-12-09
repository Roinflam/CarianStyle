package pers.roinflam.carianstyle.dynamicattr.clientsync;

import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.carianstyle.event.LivingDeathEvent;
import pers.roinflam.carianstyle.event.PlayerEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.dynamicattr.DynamicAttributeManager;
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 死亡时 Forge 不补发 MobEffectEvent.Remove / Expired，基于 MobEffect 的同步（猩红腐败、冻伤、出血、切腹等）收不到通知；
// 玩家复活后网络 ID 不变又活着，5 秒一次重同步的剪枝也拦不住，效果会一直挂着，所以在死亡、复活、登出三处主动 removeAllForEntity。
// 复活那处是兜底：死亡流程被抢先取消或改写时会漏清；复活后的玩家身上不带任何效果，无条件清空是安全的。
// removeAllForEntity 对不在集合里的实体是空操作，和 clearAll 的移除回调叠着调也不会重复广播。
@EventBusSubscriber
public class ClientSyncEffectEventHandler {

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ClientSyncEffectManager.syncDimensionToPlayer(player);
        }
    }

    // MobEffect 类的同步条目没有别的出口，只能等 5 秒一次的重同步剪枝，这里主动清，免得离线玩家的 ID 滞留
    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ClientSyncEffectManager.removeAllForEntity(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ClientSyncEffectManager.syncDimensionToPlayer(player);
        }
    }

    // 复活后是全新实体、身上没有效果，但网络 ID 和死亡前一样，不先清就会把旧条目原样同步回去
    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ClientSyncEffectManager.removeAllForEntity(player);
            ClientSyncEffectManager.syncDimensionToPlayer(player);
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }

        // MobEffect 类的同步条目只能从这里清
        ClientSyncEffectManager.removeAllForEntity(event.getEntity());

        // 移除回调会顺带清掉火焰、隐身的同步条目
        DynamicAttributeManager.clearAll(event.getEntity());
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(pers.roinflam.carianstyle.event.EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof net.minecraft.world.entity.LivingEntity living) {
            if (!living.level().isClientSide()) {
                DynamicAttributeManager.clearAll(living);
            }
        }
    }
}
