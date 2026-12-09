package com.ryouhei.taczprecision.mixin;

import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.EntityUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = EntityUtil.class, remap = false)
public interface EntityUtilInvoker {
    /** protected static EntityResult getHitResult(Projectile, Entity, Vec3, Vec3) */
    @Invoker("getHitResult")
    static EntityKineticBullet.EntityResult taczPrecision$getHitResult(Projectile bullet, Entity entity, Vec3 startVec, Vec3 endVec) {
        throw new AssertionError();
    }
}
