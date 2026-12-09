package com.ryouhei.taczprecision.mixin;

import com.ryouhei.taczprecision.compat.DamageHooks;
import com.ryouhei.taczprecision.compat.HitscanHandler;
import com.ryouhei.taczprecision.compat.PartCarrier;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.TacHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = EntityKineticBullet.class, remap = false)
public abstract class EntityKineticBulletMixin {
    @Unique
    private boolean taczPrecision$checked;
    @Unique
    private boolean taczPrecision$resolved;

    /**
     * protected void onBulletTick()：TACZ の毎tickの当たり判定。
     * 最初のサーバーtickで、高速弾ならレイキャストで全部処理して、以降の判定を止める。
     */
    @Inject(method = "onBulletTick", at = @At("HEAD"), cancellable = true)
    private void taczPrecision$onBulletTick(CallbackInfo ci) {
        EntityKineticBullet self = (EntityKineticBullet) (Object) this;
        if (self.level().isClientSide()) {
            return;
        }
        if (taczPrecision$resolved) {
            ci.cancel();
            return;
        }
        if (!taczPrecision$checked) {
            taczPrecision$checked = true;
            if (HitscanHandler.tryHitscan(self)) {
                taczPrecision$resolved = true;
                ci.cancel();
            }
        }
    }

    /** protected void onHitEntity(TacHitResult, Vec3, Vec3)：命中部位をダメージ倍率の処理に渡す */
    @Inject(method = "onHitEntity", at = @At("HEAD"))
    private void taczPrecision$beforeHitEntity(TacHitResult result, Vec3 startVec, Vec3 endVec, CallbackInfo ci) {
        DamageHooks.begin((EntityKineticBullet) (Object) this, ((PartCarrier) result).taczPrecision$getPart());
    }

    @Inject(method = "onHitEntity", at = @At("RETURN"))
    private void taczPrecision$afterHitEntity(TacHitResult result, Vec3 startVec, Vec3 endVec, CallbackInfo ci) {
        DamageHooks.end((EntityKineticBullet) (Object) this);
    }
}
