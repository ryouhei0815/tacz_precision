package com.ryouhei.taczprecision.hitbox;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * プレイヤーから PoseSnapshot を作る（サーバー・クライアント共通）。
 */
public final class PoseCapture {
    private PoseCapture() {
    }

    /**
     * @param partialTick サーバーでは 1.0（現在値）、クライアントの描画では部分tick
     * @param walkPos     walkAnimation の position
     * @param walkSpeed   walkAnimation の speed
     */
    public static PoseSnapshot capture(Player p, float partialTick, float walkPos, float walkSpeed) {
        double x = Mth.lerp(partialTick, p.xo, p.getX());
        double y = Mth.lerp(partialTick, p.yo, p.getY());
        double z = Mth.lerp(partialTick, p.zo, p.getZ());
        AABB box = p.getBoundingBox().move(x - p.getX(), y - p.getY(), z - p.getZ());

        float bodyYaw = Mth.rotLerp(partialTick, p.yBodyRotO, p.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, p.yHeadRotO, p.yHeadRot);
        float pitch = Mth.lerp(partialTick, p.xRotO, p.getXRot());

        Entity vehicle = p.getVehicle();
        boolean riding = p.isPassenger() && vehicle != null && vehicle.shouldRiderSit();
        boolean ridingLiving = riding && vehicle instanceof LivingEntity;
        float vehicleBodyYaw = 0.0F;
        if (ridingLiving) {
            LivingEntity living = (LivingEntity) vehicle;
            vehicleBodyYaw = Mth.rotLerp(partialTick, living.yBodyRotO, living.yBodyRot);
        }

        boolean mainRight = p.getMainArm() == HumanoidArm.RIGHT;
        boolean mainItem = !p.getMainHandItem().isEmpty();
        boolean offItem = !p.getOffhandItem().isEmpty();
        boolean rightHandItem = mainRight ? mainItem : offItem;
        boolean leftHandItem = mainRight ? offItem : mainItem;

        // TACZ InnerThirdPersonManager と同じ条件
        boolean gunPose = IGun.getIGunOrNull(p.getMainHandItem()) != null
                && p.getPose() != Pose.SLEEPING
                && !p.onClimbable()
                && !p.isSwimming()
                && p.getPose() != Pose.FALL_FLYING;
        float aim = 0.0F;
        if (gunPose) {
            aim = IGunOperator.fromLivingEntity(p).getSynAimingProgress();
        }

        boolean inFluid = p.isInWater() || p.isInFluidType((fluidType, height) -> p.canSwimInFluidType(fluidType));
        boolean unsupported = p.isSleeping() || p.isDeadOrDying() || p.isAutoSpinAttack();

        return new PoseSnapshot(x, y, z, bodyYaw, headYaw, pitch,
                walkPos, walkSpeed, p.getSwimAmount(partialTick), p.isCrouching(),
                p.isVisuallySwimming(), inFluid, p.isFallFlying(), p.getFallFlyingTicks() + partialTick,
                riding, ridingLiving, vehicleBodyYaw,
                rightHandItem, leftHandItem, p.isUsingItem(),
                gunPose, aim, unsupported, box);
    }
}
