package com.ryouhei.taczprecision.dummy;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ダミープレイヤーの出し入れ。
 */
public final class DummyManager {
    private static final Map<String, DummyPlayer> DUMMIES = new LinkedHashMap<>();

    private DummyManager() {
    }

    public static Collection<String> names() {
        return DUMMIES.keySet();
    }

    @Nullable
    public static DummyPlayer get(String name) {
        return DUMMIES.get(name.toLowerCase());
    }

    /**
     * @return 作ったダミー。同じ名前の本物のプレイヤーがいる場合は null
     */
    @Nullable
    public static DummyPlayer spawn(MinecraftServer server, String name, ServerLevel level, Vec3 pos, float yaw, float pitch) {
        if (server.getPlayerList().getPlayerByName(name) != null && get(name) == null) {
            return null;
        }
        remove(server, name);

        GameProfile profile = new GameProfile(UUIDUtil.createOfflinePlayerUUID("tacz_precision_dummy:" + name), name);
        DummyPlayer dummy = new DummyPlayer(server, level, profile);
        dummy.anchor = pos;
        dummy.yaw = yaw;
        dummy.pitch = pitch;

        server.getPlayerList().placeNewPlayer(new DummyConnection(), dummy);
        // 前回の保存データ（体力0のまま等）を引き継がないように整える
        dummy.setGameMode(GameType.SURVIVAL);
        dummy.setHealth(dummy.getMaxHealth());
        // 死んだまま保存されていると DeathTime が残り、体力を戻しても「死にかけ」扱いのままになる
        dummy.deathTime = 0;
        dummy.hurtTime = 0;
        dummy.removeAllEffects();
        dummy.clearFire();
        dummy.teleportTo(level, pos.x, pos.y, pos.z, yaw, pitch);
        dummy.setYHeadRot(yaw);
        dummy.yBodyRot = yaw;

        DUMMIES.put(name.toLowerCase(), dummy);
        return dummy;
    }

    public static boolean remove(MinecraftServer server, String name) {
        DummyPlayer dummy = DUMMIES.remove(name.toLowerCase());
        if (dummy == null) {
            return false;
        }
        if (server.getPlayerList().getPlayer(dummy.getUUID()) == dummy) {
            server.getPlayerList().remove(dummy);
        }
        return true;
    }

    public static int removeAll(MinecraftServer server) {
        List<String> names = new ArrayList<>(DUMMIES.keySet());
        names.forEach(n -> remove(server, n));
        return names.size();
    }

    /** 倒されたダミーを、同じ名前・場所・ポーズ・持ち物で出し直す */
    static void respawn(DummyPlayer old) {
        MinecraftServer server = old.getServer();
        String name = old.getGameProfile().getName();
        if (server == null || get(name) != old) {
            return;
        }
        ItemStack mainHand = old.getMainHandItem().copy();
        DummyPlayer.DummyPose pose = old.dummyPose;
        boolean moving = old.moving;
        DummyPlayer dummy = spawn(server, name, old.serverLevel(), old.anchor, old.yaw, old.pitch);
        if (dummy != null) {
            dummy.dummyPose = pose;
            dummy.moving = moving;
            dummy.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, mainHand);
        }
    }

    public static void setPose(DummyPlayer dummy, DummyPlayer.DummyPose pose) {
        dummy.dummyPose = pose;
    }

    public static void setMoving(DummyPlayer dummy, boolean moving) {
        dummy.moving = moving;
    }

    public static void look(DummyPlayer dummy, float yaw, float pitch) {
        dummy.yaw = yaw;
        dummy.pitch = pitch;
    }

    public static void holdCopyOf(DummyPlayer dummy, ServerPlayer from) {
        dummy.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, from.getMainHandItem().copy());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        removeAll(event.getServer());
        DUMMIES.clear();
    }
}
