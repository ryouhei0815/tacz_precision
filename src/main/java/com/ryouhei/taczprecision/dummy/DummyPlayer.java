package com.ryouhei.taczprecision.dummy;

import com.mojang.authlib.GameProfile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

/**
 * テスト用のダミープレイヤー。中身は本物の ServerPlayer なので、
 * 部位判定・ラグ補正の記録・TACZ のダメージやイベントが実プレイヤーと同じ経路を通る。
 * <p>
 * 本物のプレイヤーは接続の tick（ServerGamePacketListenerImpl#tick）から doTick が呼ばれるが、
 * ダミーには接続がないので、自分の tick から呼ぶ。
 */
public class DummyPlayer extends ServerPlayer {
    public enum DummyPose {
        STAND, CROUCH, CRAWL
    }

    DummyPose dummyPose = DummyPose.STAND;
    boolean moving;
    float yaw;
    float pitch;
    Vec3 anchor;
    private double movePhase;
    private boolean respawnScheduled;

    public DummyPlayer(MinecraftServer server, ServerLevel level, GameProfile profile) {
        super(server, level, profile);
    }

    @Override
    public void tick() {
        if (isDeadOrDying()) {
            // 倒されたら少し待って、同じ設定で出し直す（死体のまま残さない）
            if (deathTime >= 15 && !respawnScheduled) {
                respawnScheduled = true;
                getServer().execute(() -> DummyManager.respawn(this));
            }
        }
        // 動きと向きは doTick の前に決める。ポーズの記録（PlayerTickEvent の END）は doTick の中なので、
        // 後で動かすと記録が1tick古くなる
        if (!isDeadOrDying()) {
            if (moving && anchor != null) {
                // 体の向きに対して横方向に ±3 ブロック往復（最大約 0.3 ブロック/tick）
                movePhase += 0.1;
                double offset = Math.sin(movePhase) * 3.0;
                float rad = yaw * Mth.DEG_TO_RAD;
                double sideX = Math.cos(rad);
                double sideZ = Math.sin(rad);
                setPos(anchor.x + sideX * offset, anchor.y, anchor.z + sideZ * offset);
            } else if (anchor != null) {
                setPos(anchor.x, anchor.y, anchor.z);
            }
            setDeltaMovement(Vec3.ZERO);
            setYRot(yaw);
            setYHeadRot(yaw);
            yBodyRot = yaw;
            setXRot(pitch);
        }
        super.tick();
        // 本物のプレイヤーも接続の tick で doTick の直前に xo = getX() になる
        xo = getX();
        yo = getY();
        zo = getZ();
        doTick();
        if (!isDeadOrDying()) {
            yBodyRot = yaw;
        }
    }

    /**
     * 撃っても体力は減らさない（被弾の処理・ノックバック・hitlog はそのまま通る）。
     * /kill や奈落など無敵を貫通するダメージだけは通して、倒して出し直せるようにしておく
     */
    @Override
    protected void actuallyHurt(DamageSource source, float amount) {
        super.actuallyHurt(source, source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) ? amount : 0.0F);
    }

    @Override
    protected void updatePlayerPose() {
        switch (dummyPose) {
            case CROUCH -> {
                setShiftKeyDown(true);
                setPose(Pose.CROUCHING);
            }
            case CRAWL -> {
                setShiftKeyDown(false);
                setPose(Pose.SWIMMING);
            }
            default -> {
                setShiftKeyDown(false);
                super.updatePlayerPose();
            }
        }
    }
}
