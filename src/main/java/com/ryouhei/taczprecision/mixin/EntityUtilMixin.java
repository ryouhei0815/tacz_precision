package com.ryouhei.taczprecision.mixin;

import com.ryouhei.taczprecision.compat.PartEntityResult;
import com.ryouhei.taczprecision.config.PrecisionConfig;
import com.ryouhei.taczprecision.hitbox.PlayerHitTester;
import com.ryouhei.taczprecision.hitbox.PlayerPoseTracker;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.EntityUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

@Mixin(value = EntityUtil.class, remap = false)
public abstract class EntityUtilMixin {
    /**
     * protected static EntityResult getHitResult(Projectile bulletEntity, Entity entity, Vec3 startVec, Vec3 endVec)
     * <p>
     * TACZ の「1体のエンティティに当たったか」の判定。findEntityOnPath / findEntitiesOnPath（遅い弾の毎tick）と
     * HitscanHandler（高速弾）の両方から呼ばれる。プレイヤーなら部位判定に差し替える。
     * TACZ はここで HitboxHelper#getFixedBoundingBox（AABB の履歴によるラグ補正）を使うが、
     * プレイヤーはこの Mod のラグ補正だけを使い、二重に補正しない。
     */
    @Inject(method = "getHitResult", at = @At("HEAD"), cancellable = true)
    private static void taczPrecision$getHitResult(Projectile bulletEntity, Entity entity, Vec3 startVec, Vec3 endVec,
                                                   CallbackInfoReturnable<EntityKineticBullet.EntityResult> cir) {
        if (!(entity instanceof Player player) || !PrecisionConfig.partHitboxEnabled()) {
            return;
        }
        PlayerHitTester.Outcome outcome = PlayerHitTester.test(player, bulletEntity.getOwner(), startVec, endVec);
        if (!outcome.handled()) {
            return; // 寝ている等：TACZ の通常判定
        }
        if (outcome.part() == null) {
            cir.setReturnValue(null);
        } else {
            cir.setReturnValue(new PartEntityResult(player, outcome.hitPos(), outcome.part()));
        }
    }

    /**
     * findEntityOnPath / findEntitiesOnPath の中の level.getEntities(bullet, box, PROJECTILE_TARGETS)。
     * ラグ補正で巻き戻したプレイヤーは今の位置から離れていることがあるので、近くのプレイヤーも候補に加える。
     */
    @Redirect(method = {"findEntityOnPath", "findEntitiesOnPath"},
            at = @At(value = "INVOKE", remap = true,
                    target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private static List<Entity> taczPrecision$getEntities(Level level, Entity except, AABB box, Predicate<? super Entity> predicate) {
        List<Entity> entities = level.getEntities(except, box, predicate);
        if (!PrecisionConfig.partHitboxEnabled()) {
            return entities;
        }
        AABB wide = box.inflate(PlayerPoseTracker.maxRewindReach());
        List<Entity> result = null;
        for (Player player : level.players()) {
            if (player == except || !wide.intersects(player.getBoundingBox()) || entities.contains(player) || !predicate.test(player)) {
                continue;
            }
            if (result == null) {
                result = new ArrayList<>(entities);
            }
            result.add(player);
        }
        return result != null ? result : entities;
    }
}
