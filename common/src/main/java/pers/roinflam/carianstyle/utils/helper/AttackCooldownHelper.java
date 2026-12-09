package pers.roinflam.carianstyle.utils.helper;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import pers.roinflam.carianstyle.event.PlayerEvent;
import pers.roinflam.carianstyle.event.ServerStoppedEvent;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.SubscribeEvent;

import javax.annotation.Nonnull;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.ServerTickEvent;

// 伤害事件里直接清零，同一下挥击后面的蓄力判断（命定之死在 LOWEST）就读到清零后的值；Forge 47.4.13 起 Player#attack 自己的清零在方法末尾，拔刀剑直接调 hurt 不清零。
// 清零又不能去掉：水鸟乱舞的补刀段在之后的 tick 里用同一个伤害源再调 hurt，靠低蓄力挡住命定之死这类附魔每段重复触发。
// 所以挪到下一 tick 的 ServerTickEvent START，这一下的事件链那时已经走完；用 HIGHEST，排在挂 NORMAL 的补刀段任务和 DoT 前面。
// 队列只在服务端主线程读写，别的线程的调用转交过去；每刻清空，已经 isRemoved() 的旧玩家对象跳过。
@EventBusSubscriber
public final class AttackCooldownHelper {

    private static final Set<Player> PENDING = Collections.newSetFromMap(new IdentityHashMap<>());

    private static final Set<Player> SPENT = Collections.newSetFromMap(new IdentityHashMap<>());

    private AttackCooldownHelper() {
    }

    // 清零延后以后「一下挥击只结算一次」得显式记：横扫副目标、范围伤害、拔刀剑一次打中多个、主副手重复分发，本 tick 第二次起都返回 false。
    // 不影响别的附魔读到的蓄力值；客户端恒返回 true。
    public static boolean spendSwing(@Nonnull Player player) {
        if (player.level().isClientSide) {
            return true;
        }
        MinecraftServer server = player.getServer();
        if (server != null && !server.isSameThread()) {
            resetNextTick(player);
            return true;
        }
        if (!SPENT.add(player)) {
            return false;
        }
        PENDING.add(player);
        return true;
    }

    // 替代在伤害事件里直接 resetAttackStrengthTicker：这一下后面的蓄力判断仍读到出手前的值，下一 tick 起（包括水鸟乱舞的补刀段）才读到清零后的
    public static void resetNextTick(@Nonnull Player player) {
        if (player.level().isClientSide) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server != null && !server.isSameThread()) {
            server.execute(() -> resetNextTick(player));
            return;
        }
        PENDING.add(player);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onServerTick(@Nonnull ServerTickEvent.Pre event) {
        SPENT.clear();
        if (PENDING.isEmpty()) {
            return;
        }
        Player[] players = PENDING.toArray(new Player[0]);
        PENDING.clear();
        for (Player player : players) {
            if (!player.isRemoved()) {
                player.resetAttackStrengthTicker();
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(@Nonnull PlayerEvent.PlayerLoggedOutEvent event) {
        PENDING.remove(event.getEntity());
        SPENT.remove(event.getEntity());
    }

    @SubscribeEvent
    public static void onServerStopped(@Nonnull ServerStoppedEvent event) {
        PENDING.clear();
        SPENT.clear();
    }
}
