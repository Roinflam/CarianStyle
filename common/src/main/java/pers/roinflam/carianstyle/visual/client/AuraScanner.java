package pers.roinflam.carianstyle.visual.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import pers.roinflam.carianstyle.network.ClientSyncEffectManager;
import pers.roinflam.carianstyle.visual.StackHudManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;
import pers.roinflam.carianstyle.event.client.ClientTickEvent;

@EventBusSubscriber(side = EventBusSubscriber.Side.CLIENT)
public final class AuraScanner {

    // radius：方形是半边长，圆形是半径
    public record ActiveAura(int entityId, int serialId, int color, double radius,
                             AuraDisplayRegistry.AuraShape shape) {
    }

    private static final int SCAN_INTERVAL = 10;
    // 和 AuraGroundRenderer.RENDER_CULL 取同值；最大的圣域才 16 格，48 够用
    private static final double SCAN_RANGE = 48.0;

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private static int counter = 0;
    private static volatile List<ActiveAura> active = Collections.emptyList();

    private AuraScanner() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            active = Collections.emptyList();
            StackHudManager.clear();

            // 实体网络 id 按世界分配、会从小数字重用，不清的话重进世界后撞上旧 id 的实体会凭空挂上各种特效；
            // 服务端 syncDimensionToPlayer 只补发 KNOWN_SERIALS，兜不住这个
            ClientSyncEffectManager.clearClientCache();

            // 缓存里的实体拽着旧 Level，不清的话整个旧客户端世界在主菜单期间回收不掉
            SharedEntityQuery.clear();
            return;
        }
        if (++counter < SCAN_INTERVAL) {
            return;
        }
        counter = 0;
        scan(mc);
    }

    private static void scan(Minecraft mc) {
        List<AuraDisplayRegistry.AuraInfo> auras = AuraDisplayRegistry.getAuras();
        if (auras.isEmpty()) {
            active = Collections.emptyList();
            return;
        }
        AABB box = mc.player.getBoundingBox().inflate(SCAN_RANGE);
        List<LivingEntity> entities = mc.level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive);
        if (entities.isEmpty()) {
            active = Collections.emptyList();
            return;
        }
        List<ActiveAura> result = new ArrayList<>();
        for (LivingEntity entity : entities) {
            if (!mayHaveAura(entity)) {
                continue;
            }
            AuraDisplayRegistry.ScanContext ctx = new AuraDisplayRegistry.ScanContext(entity);
            for (AuraDisplayRegistry.AuraInfo info : auras) {
                double radius = info.detector().getRadius(entity, ctx);
                if (radius > 0) {
                    result.add(new ActiveAura(entity.getId(), info.serialId(), info.color(), radius, info.shape()));
                }
            }
        }
        active = result;
    }

    // 只看 isEnchanted，比建 ScanContext 便宜得多。
    // 要覆盖所有已注册光环的 SlotScope：以后加不要求举盾的手持或任意槽光环，这里得跟着放宽，不然那个光环永远不显示。
    private static boolean mayHaveAura(LivingEntity entity) {
        return hasEnchantedArmor(entity) || isBlockingWithEnchantedHand(entity);
    }

    private static boolean hasEnchantedArmor(LivingEntity entity) {
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (!stack.isEmpty() && stack.isEnchanted()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBlockingWithEnchantedHand(LivingEntity entity) {
        if (!entity.isBlocking()) {
            return false;
        }
        ItemStack main = entity.getItemBySlot(EquipmentSlot.MAINHAND);
        if (!main.isEmpty() && main.isEnchanted()) {
            return true;
        }
        ItemStack off = entity.getItemBySlot(EquipmentSlot.OFFHAND);
        return !off.isEmpty() && off.isEnchanted();
    }

    public static List<ActiveAura> getActiveAuras() {
        return active;
    }
}

