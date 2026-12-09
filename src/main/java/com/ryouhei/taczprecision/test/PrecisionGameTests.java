package com.ryouhei.taczprecision.test;

import com.ryouhei.taczprecision.PrecisionGameRules;
import com.ryouhei.taczprecision.TaczPrecision;
import com.ryouhei.taczprecision.dummy.DummyManager;
import com.ryouhei.taczprecision.dummy.DummyPlayer;
import com.ryouhei.taczprecision.hitbox.BodyPart;
import com.ryouhei.taczprecision.hitbox.PlayerHitTester;
import com.ryouhei.taczprecision.hitbox.PlayerPoseTracker;
import com.ryouhei.taczprecision.hitbox.PoseSnapshot;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * 開発用の自動テスト（./gradlew runGameTestServer）。
 * 通常のプレイでは forge.enabledGameTestNamespaces を指定しない限り実行されない。
 */
@GameTestHolder(TaczPrecision.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PrecisionGameTests {
    private PrecisionGameTests() {
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void dummyLifecycle(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        Vec3 pos = h.absoluteVec(new Vec3(1.5, 1.0, 1.5));
        DummyPlayer dummy = DummyManager.spawn(server, "SelfTest", level, pos, 0.0F, 0.0F);
        check(h, dummy != null, "spawn returned null");
        check(h, server.getPlayerList().getPlayer(dummy.getUUID()) == dummy, "dummy not in player list");
        check(h, level.players().contains(dummy), "dummy not in level");

        h.runAfterDelay(5, () -> {
            check(h, dummy.isAlive() && dummy.position().distanceTo(pos) < 0.01, "dummy moved or died: " + dummy.position());
            // 前回のテストが途中で失敗するとゲームルールが残るので、最初に戻す
            level.getGameRules().getRule(PrecisionGameRules.HEAD_SCALE).set(100, server);
            // 立ち：顔の高さを横から撃つと頭
            Vec3 eye = pos.add(0, 1.62, 0);
            PlayerHitTester.Outcome head = PlayerHitTester.test(dummy, null, eye.add(-3, 0, 0), eye.add(3, 0, 0));
            check(h, head.part() == BodyPart.HEAD, "expected HEAD, got " + head);

            // 頭のスケール 10%：首の付け根（y≈1.406）を基準に縮むので、顔の高さは外れ、付け根のすぐ上は頭
            // （腕の上端も 1.406 なので、少し上の 1.445 で撃つ。弾の太さを 0.03125 にしても腕にかからない高さ）
            level.getGameRules().getRule(PrecisionGameRules.HEAD_SCALE).set(10, server);
            PlayerHitTester.Outcome small = PlayerHitTester.test(dummy, null, eye.add(-3, 0, 0), eye.add(3, 0, 0));
            check(h, small.part() == null, "expected miss at eye height with 10% head, got " + small);
            Vec3 neck = pos.add(0, 1.445, 0);
            PlayerHitTester.Outcome nearNeck = PlayerHitTester.test(dummy, null, neck.add(-3, 0, 0), neck.add(3, 0, 0));
            check(h, nearNeck.part() == BodyPart.HEAD, "expected HEAD just above the neck with 10% head, got " + nearNeck);
            // 範囲外の値は丸める
            level.getGameRules().getRule(PrecisionGameRules.HEAD_SCALE).set(500, server);
            check(h, PrecisionGameRules.headScale(level) == 1.0F, "clamp failed");
            level.getGameRules().getRule(PrecisionGameRules.HEAD_SCALE).set(100, server);

            DummyManager.setPose(dummy, DummyPlayer.DummyPose.CRAWL);
        });

        h.runAfterDelay(25, () -> {
            check(h, dummy.getPose() == Pose.SWIMMING, "pose not SWIMMING: " + dummy.getPose());
            PoseSnapshot snap = PlayerPoseTracker.live(dummy);
            check(h, snap.swimAmount > 0.9F, "swimAmount " + snap.swimAmount);
            // 這い：顔の高さ（1.62）は空振り、地面近くは当たる
            Vec3 high = pos.add(0, 1.62, 0);
            check(h, PlayerHitTester.test(dummy, null, high.add(-3, 0, 0), high.add(3, 0, 0)).part() == null, "crawl should miss at 1.62");
            Vec3 low = pos.add(0, 0.3, 0);
            check(h, PlayerHitTester.test(dummy, null, low.add(-3, 0, 0), low.add(3, 0, 0)).part() != null, "crawl should hit at 0.3");
            dummy.invulnerableTime = 0;
            dummy.hurt(level.damageSources().generic(), 5.0F);
            check(h, dummy.getHealth() == dummy.getMaxHealth(), "dummy took damage: " + dummy.getHealth());
            dummy.hurt(level.damageSources().fellOutOfWorld(), 1000.0F);
        });

        h.runAfterDelay(60, () -> {
            DummyPlayer again = DummyManager.get("SelfTest");
            check(h, again != null && again != dummy, "dummy was not respawned");
            check(h, again.isAlive() && again.getHealth() == again.getMaxHealth(), "respawned dummy not healthy");
            check(h, again.getPose() == Pose.SWIMMING, "respawned dummy lost its pose: " + again.getPose());
            check(h, server.getPlayerList().getPlayer(dummy.getUUID()) == again, "player list still has the dead dummy");
            DummyManager.remove(server, "SelfTest");
            check(h, server.getPlayerList().getPlayer(again.getUUID()) == null, "remove failed");
            h.succeed();
        });
    }

    private static void check(GameTestHelper h, boolean ok, String message) {
        if (!ok) {
            h.fail(message);
        }
    }
}
