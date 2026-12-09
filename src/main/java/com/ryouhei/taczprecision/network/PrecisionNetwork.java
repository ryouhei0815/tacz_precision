package com.ryouhei.taczprecision.network;

import com.ryouhei.taczprecision.PrecisionGameRules;
import com.ryouhei.taczprecision.TaczPrecision;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * サーバー ⇔ クライアントの同期：頭のスケール、体の向き、ヒットスキャンのデバッグ表示。
 */
public final class PrecisionNetwork {
    private static final String VERSION = "4";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TaczPrecision.MOD_ID, "main"), () -> VERSION, VERSION::equals, VERSION::equals);

    /** クライアント側で受け取った値（%） */
    private static volatile int clientHeadScalePercent = PrecisionGameRules.HEAD_SCALE_MAX;

    private PrecisionNetwork() {
    }

    public static void init() {
        CHANNEL.messageBuilder(HeadScaleMessage.class, 0)
                .encoder(HeadScaleMessage::encode)
                .decoder(HeadScaleMessage::decode)
                .consumerMainThread(HeadScaleMessage::handle)
                .add();
        CHANNEL.messageBuilder(BodyYawMessage.class, 1)
                .encoder(BodyYawMessage::encode)
                .decoder(BodyYawMessage::decode)
                .consumerMainThread(BodyYawMessage::handle)
                .add();
        CHANNEL.messageBuilder(RayDebugMessage.class, 2, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(RayDebugMessage::encode)
                .decoder(RayDebugMessage::decode)
                .consumerMainThread(RayDebugMessage::handle)
                .add();
        CHANNEL.messageBuilder(DebugViewMessage.class, 3, NetworkDirection.PLAY_TO_SERVER)
                .encoder(DebugViewMessage::encode)
                .decoder(DebugViewMessage::decode)
                .consumerMainThread(DebugViewMessage::handle)
                .add();
    }

    // ---- ヒットスキャンのデバッグ表示 ----

    /** サーバー側：debugRender をオンにしているプレイヤー（レイの表示を送る相手） */
    private static final Set<UUID> DEBUG_VIEWERS = ConcurrentHashMap.newKeySet();
    /** レイを送る距離（始点から） */
    private static final double RAY_SEND_RANGE = 160.0;
    /** クライアント側：受け取ったレイと、受け取った時刻（ms） */
    private static final List<ReceivedRay> CLIENT_RAYS = new CopyOnWriteArrayList<>();

    public record ReceivedRay(RayDebugMessage ray, long receivedMs) {
    }

    public static boolean hasDebugViewers() {
        return !DEBUG_VIEWERS.isEmpty();
    }

    public static void sendRay(ServerLevel level, RayDebugMessage msg) {
        for (ServerPlayer player : level.players()) {
            // OP だけ（オンにした後で OP を外された人にも送らない）
            if (DEBUG_VIEWERS.contains(player.getUUID()) && player.hasPermissions(2) && player.position().distanceToSqr(msg.start()) <= RAY_SEND_RANGE * RAY_SEND_RANGE) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), msg);
            }
        }
    }

    /** クライアント → サーバー：debugRender のオン・オフを知らせる */
    public static void sendDebugView(boolean on) {
        CHANNEL.sendToServer(new DebugViewMessage(on));
    }

    static void receiveRay(RayDebugMessage msg) {
        CLIENT_RAYS.add(new ReceivedRay(msg, System.currentTimeMillis()));
        while (CLIENT_RAYS.size() > 64) {
            CLIENT_RAYS.remove(0);
        }
    }

    /** クライアント側：表示時間内のレイ。古いものはここで捨てる */
    public static List<ReceivedRay> clientRays(long keepMs) {
        long now = System.currentTimeMillis();
        CLIENT_RAYS.removeIf(r -> now - r.receivedMs() > keepMs);
        return CLIENT_RAYS;
    }

    public record DebugViewMessage(boolean on) {
        static void encode(DebugViewMessage msg, FriendlyByteBuf buf) {
            buf.writeBoolean(msg.on);
        }

        static DebugViewMessage decode(FriendlyByteBuf buf) {
            return new DebugViewMessage(buf.readBoolean());
        }

        static void handle(DebugViewMessage msg, Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer sender = ctx.get().getSender();
            if (sender == null) return;
            if (msg.on && sender.hasPermissions(2)) {
                DEBUG_VIEWERS.add(sender.getUUID());
            } else {
                DEBUG_VIEWERS.remove(sender.getUUID());
            }
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        DEBUG_VIEWERS.remove(event.getEntity().getUUID());
    }

    /**
     * 体の向き（yBodyRot）はバニラでは同期されず、クライアントが自分で計算するので、
     * 止まっているときなどにサーバーの値と最大 50° ほどずれる。部位判定はサーバーの値で行うので、
     * 見た目を判定に合わせるためにサーバーの値を送る。
     */
    private static final java.util.Map<Integer, Float> CLIENT_BODY_YAW = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * 腕振り・泳ぎアニメの位相（walkAnimation の position）も、サーバーとクライアントが別々に数えるので
     * 起点がずれる。クロール中は腕を大きく回すので、ずれがそのまま腕の判定のずれになる。体の向きと一緒に送る。
     */
    private static final java.util.Map<Integer, float[]> CLIENT_WALK = new java.util.concurrent.ConcurrentHashMap<>();

    public static void sendBodyYaw(ServerPlayer player, float yaw, float walkPos, float walkSpeed) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> player),
                new BodyYawMessage(player.getId(), yaw, walkPos, walkSpeed));
    }

    /** クライアント側：まだ反映していないサーバーの {walkPos, walkSpeed}。取り出すと消える */
    public static float[] takeClientWalk(int entityId) {
        return CLIENT_WALK.remove(entityId);
    }

    /** クライアント側：サーバーから受け取った体の向き。未受信なら null */
    public static Float clientBodyYaw(int entityId) {
        return CLIENT_BODY_YAW.get(entityId);
    }

    public static void clearClientBodyYaw() {
        CLIENT_BODY_YAW.clear();
        CLIENT_WALK.clear();
        CLIENT_RAYS.clear();
    }

    public static float clientHeadScale() {
        return clientHeadScalePercent / 100.0F;
    }

    public static void sendHeadScaleToAll(int percent) {
        CHANNEL.send(PacketDistributor.ALL.noArg(), new HeadScaleMessage(percent));
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    new HeadScaleMessage(PrecisionGameRules.headScalePercent(player.level())));
        }
    }

    public record BodyYawMessage(int entityId, float yaw, float walkPos, float walkSpeed) {
        static void encode(BodyYawMessage msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.entityId);
            buf.writeFloat(msg.yaw);
            buf.writeFloat(msg.walkPos);
            buf.writeFloat(msg.walkSpeed);
        }

        static BodyYawMessage decode(FriendlyByteBuf buf) {
            return new BodyYawMessage(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat());
        }

        static void handle(BodyYawMessage msg, Supplier<NetworkEvent.Context> ctx) {
            CLIENT_BODY_YAW.put(msg.entityId, msg.yaw);
            CLIENT_WALK.put(msg.entityId, new float[]{msg.walkPos, msg.walkSpeed});
        }
    }

    public record HeadScaleMessage(int percent) {
        static void encode(HeadScaleMessage msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.percent);
        }

        static HeadScaleMessage decode(FriendlyByteBuf buf) {
            return new HeadScaleMessage(buf.readVarInt());
        }

        static void handle(HeadScaleMessage msg, Supplier<NetworkEvent.Context> ctx) {
            clientHeadScalePercent = PrecisionGameRules.clampPercent(msg.percent);
        }
    }
}
