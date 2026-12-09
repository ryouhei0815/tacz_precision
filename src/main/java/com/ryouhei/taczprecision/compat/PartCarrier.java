package com.ryouhei.taczprecision.compat;

import com.ryouhei.taczprecision.hitbox.BodyPart;
import org.jetbrains.annotations.Nullable;

/**
 * TacHitResult に Mixin で追加するインターフェース。命中部位を着弾処理まで運ぶ。
 */
public interface PartCarrier {
    @Nullable
    BodyPart taczPrecision$getPart();
}
