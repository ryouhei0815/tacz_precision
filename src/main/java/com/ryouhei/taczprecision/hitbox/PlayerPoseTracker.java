package com.ryouhei.taczprecision.hitbox;

import com.ryouhei.taczprecision.config.PrecisionConfig;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * サーバー側で、プレイヤーごとに直近Ntick分のポーズをリングバッファに記録する。
 * <p>
 * 記録はプレイヤーtickの終わり（ServerPlayer#doTick の後）。弾の処理は次のtickのワールドtick中なので、
 * 「現在の状態」≒ 最新の記録、k tick 前 ≒ k 番目に新しい記録、として扱う。
 */
public final class PlayerPoseTracker {
    private static final Map<UUID, History> HISTORIES = new HashMap<>();
    /** テスト用：撃った人の ping に足す擬似遅延（ms）。/tacz_precision lagtest で設定。再起動で 0 に戻る */
    public static int simulatedPingMs = 0;

    private PlayerPoseTracker() {
    }

    private static final class History {
        final PoseSnapshot[] buffer;
        int head = -1;
        int size = 0;
        ResourceKey<Level> dimension;
        // サーバーでは walkAnimation が更新されないことがあるので自前で計算する（LivingEntity#calculateEntityAnimation と同じ式）
        float walkPos;
        float walkSpeed;
        double lastX, lastZ;
        boolean hasLast;
        float lastSentBodyYaw = Float.NaN;
        int ticksSinceSent;

        History(int capacity) {
            this.buffer = new PoseSnapshot[capacity];
        }

        void push(PoseSnapshot s) {
            head = (head + 1) % buffer.length;
            buffer[head] = s;
            if (size < buffer.length) size++;
        }

        /** @param back 0=最新 */
        PoseSnapshot get(int back) {
            int i = Math.floorMod(head - back, buffer.length);
            return buffer[i];
        }

        void reset() {
            head = -1;
            size = 0;
            hasLast = false;
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.side != LogicalSide.SERVER || event.phase != TickEvent.Phase.END) {
            return;
        }
        Player player = event.player;
        if (player.isSpectator()) {
            HISTORIES.remove(player.getUUID());
            return;
        }
        int capacity = PrecisionConfig.maxRewindTicks() + 1;
        History h = HISTORIES.get(player.getUUID());
        if (h == null || h.buffer.length != capacity) {
            h = new History(capacity);
            HISTORIES.put(player.getUUID(), h);
        }
        if (h.dimension != player.level().dimension()) {
            h.reset();
            h.dimension = player.level().dimension();
        }

        double dist = h.hasLast ? Mth.length(player.getX() - h.lastX, 0.0, player.getZ() - h.lastZ) : 0.0;
        h.lastX = player.getX();
        h.lastZ = player.getZ();
        h.hasLast = true;
        float target = Math.min((float) dist * 4.0F, 1.0F);
        h.walkSpeed += (target - h.walkSpeed) * 0.4F;
        h.walkPos += h.walkSpeed;

        h.push(PoseCapture.capture(player, 1.0F, h.walkPos, h.walkSpeed));

        // 体の向きと腕振りの位相をクライアントへ（向きが変わったとき＋位相合わせと新しく見え始めた人のために定期的に）
        h.ticksSinceSent++;
        if (player instanceof ServerPlayer sp
                && (Float.isNaN(h.lastSentBodyYaw) || Math.abs(Mth.wrapDegrees(sp.yBodyRot - h.lastSentBodyYaw)) > 0.05F
                || h.ticksSinceSent >= 10)) {
            h.lastSentBodyYaw = sp.yBodyRot;
            h.ticksSinceSent = 0;
            com.ryouhei.taczprecision.network.PrecisionNetwork.sendBodyYaw(sp, sp.yBodyRot, h.walkPos, h.walkSpeed);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        HISTORIES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        History h = HISTORIES.get(event.getEntity().getUUID());
        if (h != null) h.reset();
    }

    /** 記録がない場合でも使える「今」のポーズ */
    public static PoseSnapshot live(Player player) {
        History h = HISTORIES.get(player.getUUID());
        if (h == null || h.size == 0) {
            return PoseCapture.capture(player, 1.0F, player.walkAnimation.position(), player.walkAnimation.speed());
        }
        return PoseCapture.capture(player, 1.0F, h.walkPos, h.walkSpeed);
    }

    /**
     * ticksBack tick 前のポーズ。端数は前後の記録を補間する。
     */
    public static PoseSnapshot rewind(Player player, double ticksBack) {
        History h = HISTORIES.get(player.getUUID());
        if (ticksBack <= 0.0 || h == null || h.size == 0 || h.dimension != player.level().dimension()) {
            return live(player);
        }
        double t = Math.min(ticksBack, h.size - 1);
        int k = (int) Math.floor(t);
        float frac = (float) (t - k);
        PoseSnapshot newer = k == 0 ? live(player) : h.get(k);
        if (frac <= 0.0F || k + 1 >= h.size) {
            return newer;
        }
        return PoseSnapshot.lerp(newer, h.get(k + 1), frac);
    }

    /**
     * 撃った人の画面に合わせて巻き戻す tick 数（ping ＋ 描画の補間の遅れ）。
     */
    public static double rewindTicksFor(@Nullable Entity shooter, Player target) {
        if (!PrecisionConfig.SPEC.isLoaded() || !PrecisionConfig.ENABLE_LAG_COMPENSATION.get()) {
            return 0.0;
        }
        if (!(shooter instanceof ServerPlayer sp) || shooter == target) {
            return 0.0;
        }
        // ping（往復）の分に、クライアントが他プレイヤーを遅れて描く分（補間）を足す
        double ticks = (sp.latency + simulatedPingMs) / 50.0 + PrecisionConfig.interpolationTicks();
        return Mth.clamp(ticks, 0.0, PrecisionConfig.maxRewindTicks());
    }

    /** ラグ補正でずれる可能性がある最大距離の目安（エンティティ探索範囲を広げるのに使う） */
    public static double maxRewindReach() {
        return Math.min(PrecisionConfig.maxRewindTicks(), 100) * 0.7 + 2.0;
    }
}
