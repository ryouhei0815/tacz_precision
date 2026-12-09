package com.ryouhei.taczprecision.compat;

import com.ryouhei.taczprecision.config.PrecisionConfig;
import com.ryouhei.taczprecision.PrecisionGameRules;
import com.ryouhei.taczprecision.hitbox.OrientedBox;
import com.ryouhei.taczprecision.hitbox.PlayerHitboxModel;
import com.ryouhei.taczprecision.hitbox.PlayerPoseTracker;
import com.ryouhei.taczprecision.network.PrecisionNetwork;
import com.ryouhei.taczprecision.network.RayDebugMessage;
import com.ryouhei.taczprecision.mixin.EntityKineticBulletAccessor;
import com.ryouhei.taczprecision.mixin.EntityUtilInvoker;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.TacHitResult;
import com.tacz.guns.util.block.BlockRayTrace;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 高速弾のヒットスキャン。弾エンティティの最初のサーバーtick（onBulletTick の先頭）で呼ばれる。
 * <p>
 * 射程全体を一直線のレイで調べ、ブロックとエンティティを近い順に、TACZ 既存の着弾処理
 * （onHitEntity / onHitBlock）に渡す。エンティティの当たり判定は TACZ の EntityUtil#getHitResult を
 * そのまま呼ぶので、プレイヤーは Mixin 済みの部位判定、それ以外は TACZ の AABB 判定になる。
 */
public final class HitscanHandler {
    /** 1回のブロック判定・エンティティ探索で進む長さ（チャンク読み込みの確認単位でもある） */
    private static final double SEGMENT = 16.0;
    private static final int MAX_STEPS = 1024;

    private static boolean running;

    /** デバッグ表示用に集めるもの（debugRender をオンにしている人がいるときだけ） */
    private static final class DebugCollector {
        final List<RayDebugMessage.Hit> hits = new ArrayList<>();
        final List<OrientedBox> boxes = new ArrayList<>();
        final Set<Player> boxedPlayers = new HashSet<>();
    }

    @Nullable
    private static DebugCollector debug;

    private HitscanHandler() {
    }

    /** レイキャストの処理中か（hitlog の表示用） */
    public static boolean isRunning() {
        return running;
    }

    public static boolean tryHitscan(EntityKineticBullet bullet) {
        running = true;
        try {
            return doHitscan(bullet);
        } finally {
            running = false;
            debug = null;
        }
    }

    /**
     * @return レイキャストで処理した場合 true（以降このtickの TACZ の当たり判定は行わない）
     */
    private static boolean doHitscan(EntityKineticBullet bullet) {
        if (!PrecisionConfig.raycastEnabled()) {
            return false;
        }
        EntityKineticBulletAccessor acc = (EntityKineticBulletAccessor) bullet;
        if (acc.taczPrecision$isExplosion() && PrecisionConfig.EXCLUDE_EXPLOSIVE.get()) {
            return false;
        }
        Vec3 velocity = bullet.getDeltaMovement();
        double speed = velocity.length(); // ブロック/tick
        if (speed < 1.0E-6 || speed * 20.0 < PrecisionConfig.RAYCAST_SPEED_THRESHOLD.get()) {
            return false;
        }

        Level level = bullet.level();
        Entity owner = bullet.getOwner();
        Vec3 dir = velocity.scale(1.0 / speed);
        Vec3 origin = bullet.position();
        double range = Math.min(bulletRange(speed, acc.taczPrecision$getFriction(), acc.taczPrecision$getLife()),
                PrecisionConfig.RAYCAST_MAX_DISTANCE.get());

        debug = level instanceof ServerLevel && PrecisionNetwork.hasDebugViewers() ? new DebugCollector() : null;

        Set<Entity> alreadyHit = new HashSet<>();
        Vec3 cur = origin;
        Vec3 finalPoint = null;
        int steps = 0;

        while (finalPoint == null && steps++ < MAX_STEPS) {
            double remaining = range - origin.distanceTo(cur);
            if (remaining <= 1.0E-4) {
                finalPoint = cur;
                break;
            }
            Vec3 segEnd = cur.add(dir.scale(Math.min(SEGMENT, remaining)));
            if (!areChunksLoaded(level, cur, segEnd)) {
                // 読み込まれていない場所へは進まない（普通の弾も未読み込みチャンクでは止まる）
                finalPoint = cur;
                break;
            }

            BlockHitResult blockHit = BlockRayTrace.rayTraceBlocks(level,
                    new ClipContext(cur, segEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bullet));
            boolean hitBlock = blockHit.getType() != HitResult.Type.MISS;
            Vec3 hitEnd = hitBlock ? blockHit.getLocation() : segEnd;

            // エンティティ（近い順）
            for (EntityKineticBullet.EntityResult result : findTargets(bullet, owner, cur, hitEnd, alreadyHit)) {
                alreadyHit.add(result.getEntity());
                if (debug != null) {
                    debug.hits.add(new RayDebugMessage.Hit(result.getHitPos(),
                            result instanceof PartEntityResult pr ? pr.getPart().ordinal() : -1));
                }
                acc.taczPrecision$onHitEntity(new TacHitResult(result), cur, hitEnd);
                int pierce = acc.taczPrecision$getPierce() - 1;
                acc.taczPrecision$setPierce(pierce);
                if (pierce < 1 || acc.taczPrecision$isExplosion() || bullet.isRemoved()) {
                    finalPoint = result.getHitPos();
                    break;
                }
            }
            if (finalPoint != null) break;

            if (hitBlock) {
                acc.taczPrecision$onHitBlock(blockHit, cur, hitEnd);
                if (bullet.isRemoved()) {
                    finalPoint = blockHit.getLocation();
                    break;
                }
                // AmmoHitBlockEvent がキャンセルされた等で弾が残った：そのブロックを抜けた先から続ける
                Vec3 exit = blockExit(blockHit, dir);
                cur = exit.add(dir.scale(1.0E-4));
            } else {
                cur = segEnd;
            }
        }
        if (finalPoint == null) {
            finalPoint = cur;
        }
        if (debug != null) {
            PrecisionNetwork.sendRay((ServerLevel) level, new RayDebugMessage(origin, finalPoint, debug.hits, debug.boxes));
            debug = null;
        }

        // 見た目：弾エンティティは当たり判定なしでレイの終点まで飛ばし、そこで消す（クライアントの弾道表示のため）
        if (!bullet.isRemoved()) {
            int ticks = (int) Math.ceil(origin.distanceTo(finalPoint) / speed);
            acc.taczPrecision$setLife(bullet.tickCount + Math.max(ticks, 0) + 1);
        }
        return true;
    }

    /**
     * 重力を無視したときの弾の飛距離。毎tick 速度に (1 - friction) を掛ける TACZ の処理の等比級数。
     */
    public static double bulletRange(double speed, float friction, int life) {
        if (friction <= 1.0E-6F) {
            return speed * life;
        }
        double keep = 1.0 - Math.min(friction, 1.0F);
        return speed * (1.0 - Math.pow(keep, life)) / friction;
    }

    /**
     * 区間 start→end 上の当たり判定。TACZ の findEntitiesOnPath と同じ除外条件を使う。
     */
    private static List<EntityKineticBullet.EntityResult> findTargets(EntityKineticBullet bullet, @Nullable Entity owner,
                                                                      Vec3 start, Vec3 end, Set<Entity> alreadyHit) {
        Level level = bullet.level();
        List<Entity> candidates = new ArrayList<>(level.getEntities(bullet, new AABB(start, end).inflate(1.0),
                e -> e != null && e.isPickable() && !e.isSpectator() && !(e instanceof Player)));

        // プレイヤーはラグ補正で今の位置から離れていることがあるので別に集める
        Vec3 mid = start.add(end).scale(0.5);
        double reach = start.distanceTo(end) / 2.0 + PlayerPoseTracker.maxRewindReach();
        for (Player player : level.players()) {
            if (player.isPickable() && !player.isSpectator() && player.position().distanceToSqr(mid) <= reach * reach) {
                candidates.add(player);
            }
        }

        List<EntityKineticBullet.EntityResult> results = new ArrayList<>();
        for (Entity entity : candidates) {
            if (alreadyHit.contains(entity) || entity.equals(owner) || !entity.isAlive()) continue;
            if (owner != null && (entity.isPassengerOfSameVehicle(owner) || entity.equals(owner.getVehicle()))) continue;
            if (debug != null && entity instanceof Player player && debug.boxedPlayers.add(player)) {
                // 判定に使うのと同じ、巻き戻した後の部位の箱
                OrientedBox[] boxes = PlayerHitboxModel.build(
                        PlayerPoseTracker.rewind(player, PlayerPoseTracker.rewindTicksFor(owner, player)),
                        PrecisionGameRules.headScale(level));
                if (boxes != null) {
                    // 太さの分だけ広げて描く（実際に当たる範囲）
                    double radius = PrecisionConfig.rayRadius();
                    for (OrientedBox box : boxes) {
                        debug.boxes.add(box.inflated(radius));
                    }
                }
            }
            EntityKineticBullet.EntityResult result = EntityUtilInvoker.taczPrecision$getHitResult(bullet, entity, start, end);
            if (result != null) {
                results.add(result);
            }
        }
        results.sort(Comparator.comparingDouble(r -> r.getHitPos().distanceToSqr(start)));
        return results;
    }

    private static Vec3 blockExit(BlockHitResult hit, Vec3 dir) {
        AABB block = new AABB(hit.getBlockPos());
        Vec3 inside = hit.getLocation();
        Vec3 far = inside.add(dir.scale(2.0));
        Optional<Vec3> back = block.clip(far, inside);
        return back.orElse(inside.add(dir.scale(0.01)));
    }

    private static boolean areChunksLoaded(Level level, Vec3 a, Vec3 b) {
        int minX = SectionPos.blockToSectionCoord(Math.min(a.x, b.x));
        int maxX = SectionPos.blockToSectionCoord(Math.max(a.x, b.x));
        int minZ = SectionPos.blockToSectionCoord(Math.min(a.z, b.z));
        int maxZ = SectionPos.blockToSectionCoord(Math.max(a.z, b.z));
        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                if (!level.hasChunk(cx, cz)) return false;
            }
        }
        return true;
    }
}
