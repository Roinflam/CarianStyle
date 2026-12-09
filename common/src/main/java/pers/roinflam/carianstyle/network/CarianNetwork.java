package pers.roinflam.carianstyle.network;

import net.minecraft.network.FriendlyByteBuf;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

// Forge 上通道内按表里的先后编号，编号直接写进包头：新包只能加在所属通道末尾并升那个通道的版本号，插在中间新旧两端全错位；Entry.id() 只给按名字区分包的加载器用。
// 主通道 1→2 加了 EnchantmentValuesPacket：不升的话旧客户端能进新服，登录时收到不认识的包就断线，报错看不出是版本不对。
// 2→3、3→4 没加包：隐身的模型隐藏和碰撞箱屏蔽、岩石剑的不能跳都在客户端做，旧客户端能看穿隐身、照样能跳；隐藏光源方块加了亮度属性，旧客户端方块状态 id 全错位。
// 客户端行为有反作弊意义的改动，也要升主通道版本号。
public final class CarianNetwork {

    public static final String MAIN_VERSION = "4";

    public static final String VISUAL_VERSION = "1";

    public record Channel(String name, String version) {
    }

    public static final Channel MAIN = new Channel("main", MAIN_VERSION);

    public static final Channel VISUAL = new Channel("visual", VISUAL_VERSION);

    // clientHandler 在客户端主线程上调
    public record Entry<T>(Class<T> type,
                           String id,
                           Channel channel,
                           BiConsumer<T, FriendlyByteBuf> encoder,
                           Function<FriendlyByteBuf, T> decoder,
                           Consumer<T> clientHandler) {
    }

    // 通道内的先后就是 Forge 上的包编号，只能在所属通道末尾追加
    public static final List<Entry<?>> PACKETS = List.of(
            new Entry<>(ClientSyncEffectPacket.class, "client_sync_effect", MAIN,
                    ClientSyncEffectPacket::encode, ClientSyncEffectPacket::decode, ClientSyncEffectPacket::handle),
            new Entry<>(EnchantmentValuesPacket.class, "enchantment_values", MAIN,
                    EnchantmentValuesPacket::encode, EnchantmentValuesPacket::decode, EnchantmentValuesPacket::handle),
            new Entry<>(StackDisplayPacket.class, "stack_display", VISUAL,
                    StackDisplayPacket::encode, StackDisplayPacket::decode, StackDisplayPacket::handle),
            new Entry<>(AoeEffectPacket.class, "aoe_effect", VISUAL,
                    AoeEffectPacket::encode, AoeEffectPacket::decode, AoeEffectPacket::handle),
            new Entry<>(CombatArtEffectPacket.class, "combat_art_effect", VISUAL,
                    CombatArtEffectPacket::encode, CombatArtEffectPacket::decode, CombatArtEffectPacket::handle));

    private CarianNetwork() {
    }
}
