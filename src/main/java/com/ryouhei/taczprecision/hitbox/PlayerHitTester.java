package com.ryouhei.taczprecision.hitbox;

import com.ryouhei.taczprecision.PrecisionGameRules;
import com.ryouhei.taczprecision.config.PrecisionConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * プレイヤーの部位判定。遅い弾（毎tick）と高速弾（レイキャスト）の両方がここを通る。
 */
public final class PlayerHitTester {
    /** 粗い判定で AABB を広げる量。泳ぎ・這いのモデルは AABB から最大 1 ブロックほどはみ出す */
    public static final double COARSE_MARGIN = 1.0;

    private PlayerHitTester() {
    }

    /**
     * @param handled false のときは部位判定に対応しないポーズ（寝ている等）なので、呼び出し側で通常の判定を使う
     * @param part    命中した部位。外れたら null
     */
    public record Outcome(boolean handled, @Nullable BodyPart part, @Nullable Vec3 hitPos) {
        static final Outcome NOT_HANDLED = new Outcome(false, null, null);
        static final Outcome MISS = new Outcome(true, null, null);
    }

    public static Outcome test(Player target, @Nullable Entity shooter, Vec3 start, Vec3 end) {
        PoseSnapshot pose = PlayerPoseTracker.rewind(target, PlayerPoseTracker.rewindTicksFor(shooter, target));
        return test(pose, start, end, PrecisionGameRules.headScale(target.level()), PrecisionConfig.rayRadius());
    }

    public static Outcome test(PoseSnapshot pose, Vec3 start, Vec3 end, float headScale) {
        return test(pose, start, end, headScale, 0.0);
    }

    /**
     * @param radius 弾の太さ（半径）。各部位の箱をこの分だけ広げて線と交差させる
     */
    public static Outcome test(PoseSnapshot pose, Vec3 start, Vec3 end, float headScale, double radius) {
        if (pose.unsupported) {
            return Outcome.NOT_HANDLED;
        }
        // 1. 少し広げた AABB で大まかに判定
        AABB coarse = pose.box.inflate(COARSE_MARGIN + radius);
        if (!coarse.contains(start) && coarse.clip(start, end).isEmpty()) {
            return Outcome.MISS;
        }
        // 2. 当たったときだけ各部位の OBB と交差判定し、一番近い部位を採用
        OrientedBox[] boxes = PlayerHitboxModel.build(pose, headScale);
        if (boxes == null) {
            return Outcome.NOT_HANDLED;
        }
        double best = Double.MAX_VALUE;
        BodyPart bestPart = null;
        for (OrientedBox box : boxes) {
            double t = box.intersect(start, end, radius);
            if (t >= 0.0 && t < best) {
                best = t;
                bestPart = box.part;
            }
        }
        if (bestPart == null) {
            return Outcome.MISS;
        }
        return new Outcome(true, bestPart, start.lerp(end, best));
    }
}
