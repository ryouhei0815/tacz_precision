package com.ryouhei.taczprecision.mixin;

import com.ryouhei.taczprecision.compat.PartCarrier;
import com.ryouhei.taczprecision.compat.PartEntityResult;
import com.ryouhei.taczprecision.hitbox.BodyPart;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.TacHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * public TacHitResult(EntityKineticBullet.EntityResult result)：TACZ は headshot だけを写すので、部位も写す。
 */
@Mixin(value = TacHitResult.class, remap = false)
public abstract class TacHitResultMixin implements PartCarrier {
    @Unique
    private BodyPart taczPrecision$part;

    @Inject(method = "<init>(Lcom/tacz/guns/entity/EntityKineticBullet$EntityResult;)V", at = @At("TAIL"))
    private void taczPrecision$init(EntityKineticBullet.EntityResult result, CallbackInfo ci) {
        if (result instanceof PartEntityResult partResult) {
            this.taczPrecision$part = partResult.getPart();
        }
    }

    @Override
    public BodyPart taczPrecision$getPart() {
        return taczPrecision$part;
    }
}
