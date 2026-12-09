package com.ryouhei.taczprecision.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.brigadier.Command;
import com.ryouhei.taczprecision.TaczPrecision;
import com.ryouhei.taczprecision.config.PrecisionClientConfig;
import com.ryouhei.taczprecision.hitbox.OrientedBox;
import com.ryouhei.taczprecision.hitbox.PlayerHitboxModel;
import com.ryouhei.taczprecision.hitbox.PoseCapture;
import com.ryouhei.taczprecision.hitbox.PoseSnapshot;
import com.ryouhei.taczprecision.network.PrecisionNetwork;
import com.ryouhei.taczprecision.network.RayDebugMessage;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import com.ryouhei.taczprecision.mixin.WalkAnimationStateAccessor;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

/**
 * debugRender：各プレイヤーの部位 OBB を線で描く。ヒットスキャンのレイ・命中点・判定に使った巻き戻し後の箱も描く。
 * クライアントが持っている値（補間済みの位置・向き、walkAnimation）からサーバーと同じ計算で OBB を作るので、
 * モデルと線がずれていれば計算式が描画と食い違っている、ということになる。
 */
@Mod.EventBusSubscriber(modid = TaczPrecision.MOD_ID, value = Dist.CLIENT)
public final class ClientEvents {
    private static final float[][] COLORS = {
            {1.0F, 0.2F, 0.2F}, // HEAD
            {1.0F, 1.0F, 0.2F}, // BODY
            {0.2F, 0.6F, 1.0F}, // RIGHT_ARM
            {0.2F, 1.0F, 1.0F}, // LEFT_ARM
            {0.3F, 1.0F, 0.3F}, // RIGHT_LEG
            {1.0F, 0.4F, 1.0F}, // LEFT_LEG
    };

    /** レイを表示しておく時間（ms） */
    private static final long RAY_SHOW_MS = 5000L;

    private ClientEvents() {
    }

    /** 他プレイヤーの体の向きを、サーバー（部位判定）の値で上書きする。LivingEntity#tick の計算の後に走る */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.side != LogicalSide.CLIENT || event.phase != TickEvent.Phase.END) {
            return;
        }
        Player player = event.player;
        if (player == Minecraft.getInstance().player) {
            return;
        }
        Float yaw = PrecisionNetwork.clientBodyYaw(player.getId());
        if (yaw != null) {
            // 角度の連続性を保つ（yBodyRotO との補間が反対回りにならないように）
            player.yBodyRot = player.yBodyRotO + Mth.wrapDegrees(yaw - player.yBodyRotO);
        }
        float[] walk = PrecisionNetwork.takeClientWalk(player.getId());
        if (walk != null) {
            // 受け取った値はサーバーの最新 tick のもの。補間中の見た目はそれより約 WALK_LAG tick 遅れているので、その分戻す
            player.walkAnimation.setSpeed(walk[1]);
            ((WalkAnimationStateAccessor) player.walkAnimation).taczPrecision$setPosition(walk[0] - walk[1] * WALK_LAG);
        }
    }

    /** tick 終わりの時点で、補間中の他プレイヤーがサーバーの最新より何 tick 遅れているか（3 tick 補間の 1 tick 目） */
    private static final float WALK_LAG = 2.0F;

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        PrecisionNetwork.clearClientBodyYaw();
    }

    /** debugRender がオンなら、ヒットスキャンのレイを送ってもらうようサーバーに伝える */
    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        if (PrecisionClientConfig.DEBUG_RENDER.get()) {
            PrecisionNetwork.sendDebugView(true);
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !PrecisionClientConfig.DEBUG_RENDER.get()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        float partialTick = event.getPartialTick();
        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(DebugRenderTypes.LINES_SEE_THROUGH);

        for (Player player : mc.level.players()) {
            if (player == mc.player && !camera.isDetached()) {
                continue;
            }
            if (player.isSpectator() || player.isInvisible()) {
                continue;
            }
            PoseSnapshot pose = PoseCapture.capture(player, partialTick,
                    player.walkAnimation.position(partialTick), player.walkAnimation.speed(partialTick));
            OrientedBox[] boxes = PlayerHitboxModel.build(pose, PrecisionNetwork.clientHeadScale());
            if (boxes == null) {
                continue;
            }
            for (OrientedBox box : boxes) {
                float[] c = COLORS[box.part.ordinal()];
                drawBox(poseStack, lines, box, cam, c[0], c[1], c[2], 1.0F);
            }
        }
        // ヒットスキャンのレイ（サーバーから受け取ったもの）。白い線＝レイ、十字＝命中点、薄い箱＝判定に使った巻き戻し後の部位
        for (PrecisionNetwork.ReceivedRay received : PrecisionNetwork.clientRays(RAY_SHOW_MS)) {
            float age = (System.currentTimeMillis() - received.receivedMs()) / (float) RAY_SHOW_MS;
            float alpha = Mth.clamp(1.0F - age * age, 0.15F, 1.0F);
            RayDebugMessage ray = received.ray();
            drawLine(poseStack, lines, ray.start(), ray.end(), cam, 1.0F, 1.0F, 1.0F, alpha);
            for (OrientedBox box : ray.boxes()) {
                float[] c = COLORS[box.part.ordinal()];
                drawBox(poseStack, lines, box, cam, c[0] * 0.6F, c[1] * 0.6F, c[2] * 0.6F, alpha * 0.8F);
            }
            for (RayDebugMessage.Hit hit : ray.hits()) {
                float[] c = hit.part() >= 0 && hit.part() < COLORS.length ? COLORS[hit.part()] : new float[]{0.7F, 0.7F, 0.7F};
                drawCross(poseStack, lines, hit.pos(), cam, 0.12, c[0], c[1], c[2], alpha);
            }
        }
        buffers.endBatch(DebugRenderTypes.LINES_SEE_THROUGH);
    }

    private static void drawLine(PoseStack poseStack, VertexConsumer lines, Vec3 a, Vec3 b, Vec3 cam,
                                 float r, float g, float bl, float alpha) {
        Vec3 d = b.subtract(a);
        double len = d.length();
        if (len < 1.0E-6) return;
        float nx = (float) (d.x / len), ny = (float) (d.y / len), nz = (float) (d.z / len);
        PoseStack.Pose pose = poseStack.last();
        lines.vertex(pose.pose(), (float) (a.x - cam.x), (float) (a.y - cam.y), (float) (a.z - cam.z))
                .color(r, g, bl, alpha).normal(pose.normal(), nx, ny, nz).endVertex();
        lines.vertex(pose.pose(), (float) (b.x - cam.x), (float) (b.y - cam.y), (float) (b.z - cam.z))
                .color(r, g, bl, alpha).normal(pose.normal(), nx, ny, nz).endVertex();
    }

    private static void drawCross(PoseStack poseStack, VertexConsumer lines, Vec3 p, Vec3 cam, double s,
                                  float r, float g, float b, float alpha) {
        drawLine(poseStack, lines, p.add(-s, 0, 0), p.add(s, 0, 0), cam, r, g, b, alpha);
        drawLine(poseStack, lines, p.add(0, -s, 0), p.add(0, s, 0), cam, r, g, b, alpha);
        drawLine(poseStack, lines, p.add(0, 0, -s), p.add(0, 0, s), cam, r, g, b, alpha);
    }

    private static void drawBox(PoseStack poseStack, VertexConsumer lines, OrientedBox box, Vec3 cam, float r, float g, float b, float alpha) {
        poseStack.pushPose();
        poseStack.translate(box.cx - cam.x, box.cy - cam.y, box.cz - cam.z);
        Matrix3f rot = new Matrix3f(
                (float) box.axes[0][0], (float) box.axes[0][1], (float) box.axes[0][2],
                (float) box.axes[1][0], (float) box.axes[1][1], (float) box.axes[1][2],
                (float) box.axes[2][0], (float) box.axes[2][1], (float) box.axes[2][2]);
        // 鏡映（det<0）になっている場合は1軸を反転して回転行列にする。箱は対称なので形は変わらない
        if (rot.determinant() < 0.0F) {
            rot.m00(-rot.m00()).m01(-rot.m01()).m02(-rot.m02());
        }
        poseStack.mulPose(new Quaternionf().setFromNormalized(rot));
        AABB local = new AABB(-box.half[0], -box.half[1], -box.half[2], box.half[0], box.half[1], box.half[2]);
        LevelRenderer.renderLineBox(poseStack, lines, local, r, g, b, alpha);
        poseStack.popPose();
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        // サーバー側の /tacz_precision と分けるため、クライアント側は別名にする
        event.getDispatcher().register(Commands.literal("tacz_precision_debug")
                .requires(s -> s.hasPermission(2))
                .executes(ctx -> {
                    boolean next = !PrecisionClientConfig.DEBUG_RENDER.get();
                    PrecisionClientConfig.DEBUG_RENDER.set(next);
                    if (Minecraft.getInstance().getConnection() != null) {
                        PrecisionNetwork.sendDebugView(next);
                    }
                    Minecraft.getInstance().gui.getChat().addMessage(
                            Component.literal("[TaCZ Precision] debugRender = " + next));
                    return Command.SINGLE_SUCCESS;
                }));
    }
}
