package com.ryouhei.taczprecision;

import com.ryouhei.taczprecision.network.PrecisionNetwork;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;

/**
 * ゲームルール。
 * <p>
 * taczPrecisionHeadScale：頭の当たり判定の大きさ（%）。10〜100（0.1倍〜1倍）。
 * ゲームルールは整数か真偽値しか持てないので、パーセントで指定する。範囲外の値は 10〜100 に丸める。
 * 例：/gamerule taczPrecisionHeadScale 50 → 頭の箱が各辺 0.5 倍（首の付け根を基準に縮む）
 */
public final class PrecisionGameRules {
    public static final int HEAD_SCALE_MIN = 10;
    public static final int HEAD_SCALE_MAX = 100;

    public static final GameRules.Key<GameRules.IntegerValue> HEAD_SCALE = GameRules.register(
            "taczPrecisionHeadScale", GameRules.Category.PLAYER,
            GameRules.IntegerValue.create(HEAD_SCALE_MAX, (server, value) -> PrecisionNetwork.sendHeadScaleToAll(clampPercent(value.get()))));

    private PrecisionGameRules() {
    }

    /** クラスを読み込んでルールを登録する（MOD の初期化時に呼ぶ） */
    public static void init() {
    }

    public static int clampPercent(int percent) {
        return Mth.clamp(percent, HEAD_SCALE_MIN, HEAD_SCALE_MAX);
    }

    public static int headScalePercent(Level level) {
        return clampPercent(level.getGameRules().getInt(HEAD_SCALE));
    }

    public static float headScale(Level level) {
        return headScalePercent(level) / 100.0F;
    }
}
