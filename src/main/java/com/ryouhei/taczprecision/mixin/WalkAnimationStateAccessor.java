package com.ryouhei.taczprecision.mixin;

import net.minecraft.world.entity.WalkAnimationState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 他プレイヤーの腕振り・泳ぎの位相をサーバーの値に合わせるため、position を書き換える */
@Mixin(WalkAnimationState.class)
public interface WalkAnimationStateAccessor {
    @Accessor("position")
    void taczPrecision$setPosition(float position);
}
