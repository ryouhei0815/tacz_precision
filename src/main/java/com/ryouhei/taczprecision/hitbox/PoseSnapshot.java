package com.ryouhei.taczprecision.hitbox;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/**
 * ある瞬間のプレイヤーの「位置＋ポーズ計算に必要な値」。
 * サーバー側では毎tick記録してラグ補正に使い、クライアント側ではデバッグ描画に使う。
 */
public final class PoseSnapshot {
    public final double x, y, z;
    /** 描画上の体の向き（度） */
    public final float bodyYaw;
    /** 頭の向き（度） */
    public final float headYaw;
    /** 頭の上下（度） */
    public final float pitch;
    /** walkAnimation の position / speed 相当 */
    public final float walkPos, walkSpeed;
    /** 泳ぎ・這いへの移行量 0〜1 */
    public final float swimAmount;
    public final boolean crouching;
    /** Pose.SWIMMING（泳ぎ・這い・TACZの伏せ） */
    public final boolean visuallySwimming;
    /** 液体の中にいる（泳ぎのときの体の傾きが変わる） */
    public final boolean inFluid;
    public final boolean fallFlying;
    public final float fallFlyingTicks;
    /** 乗り物に座っている */
    public final boolean riding;
    public final boolean ridingLiving;
    public final float vehicleBodyYaw;
    public final boolean rightHandItem, leftHandItem;
    public final boolean usingItem;
    /** TACZの銃を構える三人称ポーズ（デフォルトアニメーション相当） */
    public final boolean gunPose;
    public final float aimingProgress;
    /** 寝ている・死亡中など、部位判定に対応しない状態 */
    public final boolean unsupported;
    /** その時点の当たり判定（粗い判定用） */
    public final AABB box;

    public PoseSnapshot(double x, double y, double z, float bodyYaw, float headYaw, float pitch,
                        float walkPos, float walkSpeed, float swimAmount, boolean crouching,
                        boolean visuallySwimming, boolean inFluid, boolean fallFlying, float fallFlyingTicks,
                        boolean riding, boolean ridingLiving, float vehicleBodyYaw,
                        boolean rightHandItem, boolean leftHandItem, boolean usingItem,
                        boolean gunPose, float aimingProgress, boolean unsupported, AABB box) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.bodyYaw = bodyYaw;
        this.headYaw = headYaw;
        this.pitch = pitch;
        this.walkPos = walkPos;
        this.walkSpeed = walkSpeed;
        this.swimAmount = swimAmount;
        this.crouching = crouching;
        this.visuallySwimming = visuallySwimming;
        this.inFluid = inFluid;
        this.fallFlying = fallFlying;
        this.fallFlyingTicks = fallFlyingTicks;
        this.riding = riding;
        this.ridingLiving = ridingLiving;
        this.vehicleBodyYaw = vehicleBodyYaw;
        this.rightHandItem = rightHandItem;
        this.leftHandItem = leftHandItem;
        this.usingItem = usingItem;
        this.gunPose = gunPose;
        this.aimingProgress = aimingProgress;
        this.unsupported = unsupported;
        this.box = box;
    }

    /**
     * a（新しい側）と b（古い側）の間を補間する。t=0 で a、t=1 で b。
     * 連続値は補間し、真偽値は近い方を使う。
     */
    public static PoseSnapshot lerp(PoseSnapshot a, PoseSnapshot b, float t) {
        if (t <= 0.0F) return a;
        if (t >= 1.0F) return b;
        PoseSnapshot n = t < 0.5F ? a : b;
        double x = Mth.lerp(t, a.x, b.x);
        double y = Mth.lerp(t, a.y, b.y);
        double z = Mth.lerp(t, a.z, b.z);
        AABB box = n.box.move(x - n.x, y - n.y, z - n.z);
        return new PoseSnapshot(
                x, y, z,
                Mth.rotLerp(t, a.bodyYaw, b.bodyYaw), Mth.rotLerp(t, a.headYaw, b.headYaw), Mth.lerp(t, a.pitch, b.pitch),
                Mth.lerp(t, a.walkPos, b.walkPos), Mth.lerp(t, a.walkSpeed, b.walkSpeed), Mth.lerp(t, a.swimAmount, b.swimAmount),
                n.crouching, n.visuallySwimming, n.inFluid, n.fallFlying, Mth.lerp(t, a.fallFlyingTicks, b.fallFlyingTicks),
                n.riding, n.ridingLiving, Mth.rotLerp(t, a.vehicleBodyYaw, b.vehicleBodyYaw),
                n.rightHandItem, n.leftHandItem, n.usingItem,
                n.gunPose, Mth.lerp(t, a.aimingProgress, b.aimingProgress), a.unsupported || b.unsupported, box);
    }
}
