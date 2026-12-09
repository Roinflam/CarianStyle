package pers.roinflam.carianstyle.network;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.carianstyle.event.PlayerEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import net.minecraft.world.item.ItemStack;
import pers.roinflam.carianstyle.base.enchantment.EquipmentStamp;
import pers.roinflam.carianstyle.visual.EquipmentEnchantContext;
import pers.roinflam.carianstyle.visual.StackDisplayRegistry;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.ServerTickEvent;

// 每个玩家每轮只建一次 EquipmentEnchantContext 给全部读取器共用，不然同一件装备的附魔 NBT 一轮要被反复解析几十遍。
// 轮询间隔 5 刻：冷却显示的是整秒、叠层变化受攻速限制、HUD 进度条还有平滑，0.25 秒的延迟看不出来；手感钝了改回 3。
// 不按 UUID 把玩家错开到不同刻：只削峰不降总量，还让 LAST_SENT 的差量比对脱离「同一轮状态一致」的前提。
// 不跳过装备没变的玩家：叠层大多来自计数器、冷却、属性修正器，装备快照只用来门控，跳过会让数字卡住。
@EventBusSubscriber
public final class StackDisplayManager {

    private static final int POLL_INTERVAL = 5;

    private static int tickCounter = 0;

    // 只在服务端主线程访问
    private static final Map<UUID, Map<Integer, StackDisplayRegistry.Stacks>> LAST_SENT = new HashMap<>();

    private StackDisplayManager() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (++tickCounter < POLL_INTERVAL) {
            return;
        }
        tickCounter = 0;

        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }
        List<StackDisplayRegistry.Entry> providers = StackDisplayRegistry.getEntries();
        if (providers.isEmpty()) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            pollAndSync(player, providers);
        }
    }

    private static void pollAndSync(ServerPlayer player, List<StackDisplayRegistry.Entry> providers) {
        EquipmentEnchantContext equipmentContext = contextFor(player);

        Map<Integer, StackDisplayRegistry.Stacks> current = null;
        for (StackDisplayRegistry.Entry entry : providers) {
            StackDisplayRegistry.Stacks stacks;
            try {
                stacks = entry.provider().getStacks(player, equipmentContext);
            } catch (Exception ex) {
                // 一个读取器出错不能连累别的附魔显示
                stacks = StackDisplayRegistry.Stacks.NONE;
            }
            if (stacks == null || stacks.count() <= 0) {
                continue;
            }
            if (current == null) {
                current = new HashMap<>();
            }
            current.put(entry.serialId(), stacks);
        }
        if (current == null) {
            current = Collections.emptyMap();
        }

        UUID uuid = player.getUUID();
        Map<Integer, StackDisplayRegistry.Stacks> last = LAST_SENT.getOrDefault(uuid, Collections.emptyMap());
        if (current.equals(last)) {
            // Stacks 是 record，equals 按值比较
            return;
        }

        VisualNetwork.sendToPlayer(player, new StackDisplayPacket(current));

        if (current.isEmpty()) {
            LAST_SENT.remove(uuid);
        } else {
            LAST_SENT.put(uuid, new HashMap<>(current));
        }
    }

    // 到了强制重建，兜底原地改附魔这种看不出来的情况
    private static final int CONTEXT_MAX_ROUNDS = 4;

    private static final class ContextCache {
        final EquipmentStamp[] stamps = new EquipmentStamp[5];
        EquipmentEnchantContext context;
        int rounds;

        ContextCache() {
            for (int i = 0; i < stamps.length; i++) {
                stamps[i] = new EquipmentStamp();
            }
        }
    }

    // 只在服务端主线程访问，登出时清
    private static final Map<UUID, ContextCache> CONTEXTS = new HashMap<>();

    // 5 件的 EquipmentStamp 都没变（同一个物品对象、附魔列表标签对象和长度都没变）就沿用上一轮的快照。
    // 读取器照旧每轮都调，只省掉解析附魔 NBT 和查注册表。
    private static EquipmentEnchantContext contextFor(ServerPlayer player) {
        ContextCache cache = CONTEXTS.computeIfAbsent(player.getUUID(), uuid -> new ContextCache());
        boolean changed = cache.stamps[0].update(player.getMainHandItem());
        int i = 1;
        for (ItemStack armor : player.getArmorSlots()) {
            if (i >= cache.stamps.length) {
                changed = true;
                break;
            }
            changed |= cache.stamps[i++].update(armor);
        }
        if (changed || cache.context == null || ++cache.rounds >= CONTEXT_MAX_ROUNDS) {
            cache.context = new EquipmentEnchantContext(player);
            cache.rounds = 0;
        }
        return cache.context;
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_SENT.remove(event.getEntity().getUUID());
        CONTEXTS.remove(event.getEntity().getUUID());
    }
}
