package com.ryouhei.taczprecision.hitbox;

import net.minecraft.util.Mth;
import org.joml.Matrix4d;
import org.joml.Vector3d;

/**
 * PoseSnapshot から6部位の OBB を作る。
 * <p>
 * バニラ 1.20.1 の描画処理をそのまま式で再現している：
 * <ul>
 *   <li>EntityRenderDispatcher：位置＋getRenderOffset（しゃがみで y-0.125）</li>
 *   <li>LivingEntityRenderer#setupRotations / PlayerRenderer#setupRotations：体の向き、泳ぎ・エリトラの傾き</li>
 *   <li>scale(-1,-1,1)、PlayerRenderer#scale(0.9375)、translate(0,-1.501,0)</li>
 *   <li>HumanoidModel#setupAnim：頭の向き、腕と脚の振り、しゃがみ、乗車、泳ぎ</li>
 *   <li>TACZ の三人称デフォルトアニメーション（ThirdPersonManager の default）：銃を構えた腕</li>
 * </ul>
 * 腕の揺れ（bob）や Player Animator など、クライアントだけのアニメーションは含まない。
 */
public final class PlayerHitboxModel {
    public static final float PLAYER_SCALE = 0.9375F;
    private static final float PI = (float) Math.PI;
    private static final float DEG = PI / 180.0F;

    private PlayerHitboxModel() {
    }

    /** ModelPart の位置と回転（px / ラジアン） */
    private static final class Part {
        float x, y, z, xRot, yRot, zRot;

        Part(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    public static OrientedBox[] build(PoseSnapshot s) {
        return build(s, 1.0F);
    }

    /**
     * @param headScale 頭の箱の大きさの倍率（0.1〜1）。首の付け根（底面の中心）を基準に各辺を縮める
     * @return BodyPart の ordinal 順の OBB 配列。unsupported なポーズなら null
     */
    public static OrientedBox[] build(PoseSnapshot s, float headScale) {
        if (s.unsupported) {
            return null;
        }

        // ---- LivingEntityRenderer#render：体の向きと頭の相対角 ----
        float bodyYaw = s.bodyYaw;
        float netHeadYaw = s.headYaw - bodyYaw;
        if (s.riding && s.ridingLiving) {
            bodyYaw = s.vehicleBodyYaw;
            float f3 = Mth.clamp(Mth.wrapDegrees(s.headYaw - bodyYaw), -85.0F, 85.0F);
            bodyYaw = s.headYaw - f3;
            if (f3 * f3 > 2500.0F) {
                bodyYaw += f3 * 0.2F;
            }
            netHeadYaw = s.headYaw - bodyYaw;
        }
        netHeadYaw = Mth.wrapDegrees(netHeadYaw);
        float headPitch = s.pitch;

        float limbSwing = 0.0F;
        float limbAmount = 0.0F;
        if (!s.riding) {
            limbSwing = s.walkPos;
            limbAmount = Math.min(s.walkSpeed, 1.0F);
        }

        // ---- HumanoidModel#setupAnim ----
        Part head = new Part(0, 0, 0);
        Part body = new Part(0, 0, 0);
        Part rightArm = new Part(-5, 2, 0);
        Part leftArm = new Part(5, 2, 0);
        Part rightLeg = new Part(-1.9F, 12, 0);
        Part leftLeg = new Part(1.9F, 12, 0);

        boolean elytra = s.fallFlying && s.fallFlyingTicks > 4.0F;
        head.yRot = netHeadYaw * DEG;
        if (elytra) {
            head.xRot = -PI / 4.0F;
        } else if (s.swimAmount > 0.0F) {
            float from = headPitch * DEG;
            head.xRot = s.visuallySwimming ? rotlerpRad(s.swimAmount, from, -PI / 4.0F) : from;
        } else {
            head.xRot = headPitch * DEG;
        }

        rightArm.xRot = Mth.cos(limbSwing * 0.6662F + PI) * 2.0F * limbAmount * 0.5F;
        leftArm.xRot = Mth.cos(limbSwing * 0.6662F) * 2.0F * limbAmount * 0.5F;
        rightLeg.xRot = Mth.cos(limbSwing * 0.6662F) * 1.4F * limbAmount;
        leftLeg.xRot = Mth.cos(limbSwing * 0.6662F + PI) * 1.4F * limbAmount;
        rightLeg.yRot = 0.005F;
        leftLeg.yRot = -0.005F;
        rightLeg.zRot = 0.005F;
        leftLeg.zRot = -0.005F;
        if (s.riding) {
            rightArm.xRot += -PI / 5.0F;
            leftArm.xRot += -PI / 5.0F;
            rightLeg.xRot = -1.4137167F;
            rightLeg.yRot = PI / 10.0F;
            rightLeg.zRot = 0.07853982F;
            leftLeg.xRot = -1.4137167F;
            leftLeg.yRot = -PI / 10.0F;
            leftLeg.zRot = -0.07853982F;
        }

        // ArmPose.ITEM（手に何か持っている）
        if (s.rightHandItem) {
            rightArm.xRot = rightArm.xRot * 0.5F - PI / 10.0F;
        }
        if (s.leftHandItem) {
            leftArm.xRot = leftArm.xRot * 0.5F - PI / 10.0F;
        }

        if (s.crouching) {
            body.xRot = 0.5F;
            rightArm.xRot += 0.4F;
            leftArm.xRot += 0.4F;
            rightLeg.z = 4.0F;
            leftLeg.z = 4.0F;
            rightLeg.y = 12.2F;
            leftLeg.y = 12.2F;
            head.y = 4.2F;
            body.y = 3.2F;
            leftArm.y = 5.2F;
            rightArm.y = 5.2F;
        }

        if (s.swimAmount > 0.0F) {
            float sw = s.swimAmount;
            float f5 = limbSwing % 26.0F;
            if (!s.usingItem) {
                if (f5 < 14.0F) {
                    float q = quadraticArmUpdate(f5) / quadraticArmUpdate(14.0F);
                    leftArm.xRot = rotlerpRad(sw, leftArm.xRot, 0.0F);
                    rightArm.xRot = Mth.lerp(sw, rightArm.xRot, 0.0F);
                    leftArm.yRot = rotlerpRad(sw, leftArm.yRot, PI);
                    rightArm.yRot = Mth.lerp(sw, rightArm.yRot, PI);
                    leftArm.zRot = rotlerpRad(sw, leftArm.zRot, PI + 1.8707964F * q);
                    rightArm.zRot = Mth.lerp(sw, rightArm.zRot, PI - 1.8707964F * q);
                } else if (f5 < 22.0F) {
                    float f6 = (f5 - 14.0F) / 8.0F;
                    leftArm.xRot = rotlerpRad(sw, leftArm.xRot, PI / 2.0F * f6);
                    rightArm.xRot = Mth.lerp(sw, rightArm.xRot, PI / 2.0F * f6);
                    leftArm.yRot = rotlerpRad(sw, leftArm.yRot, PI);
                    rightArm.yRot = Mth.lerp(sw, rightArm.yRot, PI);
                    leftArm.zRot = rotlerpRad(sw, leftArm.zRot, 5.012389F - 1.8707964F * f6);
                    rightArm.zRot = Mth.lerp(sw, rightArm.zRot, 1.2707963F + 1.8707964F * f6);
                } else {
                    float f3 = (f5 - 22.0F) / 4.0F;
                    leftArm.xRot = rotlerpRad(sw, leftArm.xRot, PI / 2.0F - PI / 2.0F * f3);
                    rightArm.xRot = Mth.lerp(sw, rightArm.xRot, PI / 2.0F - PI / 2.0F * f3);
                    leftArm.yRot = rotlerpRad(sw, leftArm.yRot, PI);
                    rightArm.yRot = Mth.lerp(sw, rightArm.yRot, PI);
                    leftArm.zRot = rotlerpRad(sw, leftArm.zRot, PI);
                    rightArm.zRot = Mth.lerp(sw, rightArm.zRot, PI);
                }
            }
            leftLeg.xRot = Mth.lerp(sw, leftLeg.xRot, 0.3F * Mth.cos(limbSwing * 0.33333334F + PI));
            rightLeg.xRot = Mth.lerp(sw, rightLeg.xRot, 0.3F * Mth.cos(limbSwing * 0.33333334F));
        }

        // TACZ：HumanoidModel#setupAnim の TAIL で腕を上書きする（ThirdPersonManager の default）
        if (s.gunPose) {
            if (s.aimingProgress <= 0.0F) {
                rightArm.yRot = -0.3F + head.yRot;
                leftArm.yRot = 0.8F + head.yRot;
                rightArm.xRot = -1.4F + head.xRot;
                leftArm.xRot = -1.4F + head.xRot;
            } else {
                float lerp1 = Mth.lerp(s.aimingProgress, 0.3F, 0.35F);
                float lerp2 = Mth.lerp(s.aimingProgress, 1.4F, 1.6F);
                rightArm.yRot = -lerp1 + head.yRot;
                leftArm.yRot = 0.8F + head.yRot;
                rightArm.xRot = -lerp2 + head.xRot;
                leftArm.xRot = -lerp2 + head.xRot;
            }
        }

        // ---- 描画のポーズスタック（モデル空間 → ワールド） ----
        Matrix4d root = new Matrix4d().translation(s.x, s.y, s.z);
        if (s.crouching) {
            root.translate(0.0, -0.125, 0.0);
        }
        root.rotateY((180.0F - bodyYaw) * DEG);
        if (s.fallFlying) {
            float ticks = s.fallFlyingTicks;
            float f2 = Mth.clamp(ticks * ticks / 100.0F, 0.0F, 1.0F);
            root.rotateX(f2 * (-90.0F - s.pitch) * DEG);
        } else if (s.swimAmount > 0.0F) {
            float f3 = s.inFluid ? -90.0F - s.pitch : -90.0F;
            root.rotateX(Mth.lerp(s.swimAmount, 0.0F, f3) * DEG);
            if (s.visuallySwimming) {
                root.translate(0.0, -1.0, 0.3);
            }
        }
        root.scale(-PLAYER_SCALE, -PLAYER_SCALE, PLAYER_SCALE);
        root.translate(0.0, -1.501, 0.0);

        OrientedBox[] boxes = new OrientedBox[6];
        // 頭はピボット（首の付け根＝底面の中心）を基準に縮める
        boxes[BodyPart.HEAD.ordinal()] = toBox(root, head, BodyPart.HEAD, Mth.clamp(headScale, 0.1F, 1.0F));
        boxes[BodyPart.BODY.ordinal()] = toBox(root, body, BodyPart.BODY, 1.0F);
        boxes[BodyPart.RIGHT_ARM.ordinal()] = toBox(root, rightArm, BodyPart.RIGHT_ARM, 1.0F);
        boxes[BodyPart.LEFT_ARM.ordinal()] = toBox(root, leftArm, BodyPart.LEFT_ARM, 1.0F);
        boxes[BodyPart.RIGHT_LEG.ordinal()] = toBox(root, rightLeg, BodyPart.RIGHT_LEG, 1.0F);
        boxes[BodyPart.LEFT_LEG.ordinal()] = toBox(root, leftLeg, BodyPart.LEFT_LEG, 1.0F);
        return boxes;
    }

    /**
     * ModelPart#translateAndRotate と同じ変換をしてから、箱を OBB にする
     *
     * @param scale パーツのピボットを基準にした箱の倍率
     */
    private static OrientedBox toBox(Matrix4d root, Part p, BodyPart part, float scale) {
        Matrix4d m = new Matrix4d(root)
                .translate(p.x / 16.0, p.y / 16.0, p.z / 16.0)
                .rotateZYX(p.zRot, p.yRot, p.xRot);
        Vector3d c = m.transformPosition(new Vector3d(
                (part.minX + part.sizeX / 2.0) / 16.0 * scale,
                (part.minY + part.sizeY / 2.0) / 16.0 * scale,
                (part.minZ + part.sizeZ / 2.0) / 16.0 * scale));
        double[][] axes = new double[3][];
        double[] len = new double[3];
        for (int i = 0; i < 3; i++) {
            Vector3d axis = m.transformDirection(new Vector3d(i == 0 ? 1 : 0, i == 1 ? 1 : 0, i == 2 ? 1 : 0));
            len[i] = axis.length();
            axis.div(len[i]);
            axes[i] = new double[]{axis.x, axis.y, axis.z};
        }
        double[] half = {
                part.sizeX / 32.0 * len[0] * scale,
                part.sizeY / 32.0 * len[1] * scale,
                part.sizeZ / 32.0 * len[2] * scale
        };
        return new OrientedBox(part, c.x, c.y, c.z, axes, half);
    }

    /** HumanoidModel#rotlerpRad */
    private static float rotlerpRad(float amount, float from, float to) {
        float f = (to - from) % (PI * 2.0F);
        if (f < -PI) f += PI * 2.0F;
        if (f >= PI) f -= PI * 2.0F;
        return from + amount * f;
    }

    /** HumanoidModel#quadraticArmUpdate */
    private static float quadraticArmUpdate(float limbSwing) {
        return -65.0F * limbSwing + limbSwing * limbSwing;
    }
}
