package com.ryouhei.taczprecision.mixin;

import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.TacHitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * EntityKineticBullet の private フィールドと protected な着弾処理へのアクセス。
 * 名前と引数は TACZ 1.1.4〜1.1.7-hotfix（1.2.0-hotfix も同じ）で確認済み。
 */
@Mixin(value = EntityKineticBullet.class, remap = false)
public interface EntityKineticBulletAccessor {
    @Accessor("pierce")
    int taczPrecision$getPierce();

    @Accessor("pierce")
    void taczPrecision$setPierce(int pierce);

    @Accessor("explosion")
    boolean taczPrecision$isExplosion();

    @Accessor("life")
    int taczPrecision$getLife();

    @Accessor("life")
    void taczPrecision$setLife(int life);

    @Accessor("friction")
    float taczPrecision$getFriction();

    /** protected void onHitEntity(TacHitResult result, Vec3 startVec, Vec3 endVec) */
    @Invoker("onHitEntity")
    void taczPrecision$onHitEntity(TacHitResult result, Vec3 startVec, Vec3 endVec);

    /** protected void onHitBlock(BlockHitResult result, Vec3 startVec, Vec3 endVec) */
    @Invoker("onHitBlock")
    void taczPrecision$onHitBlock(BlockHitResult result, Vec3 startVec, Vec3 endVec);
}
