package com.ryouhei.taczprecision.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.ryouhei.taczprecision.dummy.DummyManager;
import com.ryouhei.taczprecision.dummy.DummyPlayer;
import com.ryouhei.taczprecision.hitbox.PlayerPoseTracker;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * /tacz_precision dummy spawn [名前]          … 自分の位置・向きにダミーを出す（既定の名前 Dummy）
 * /tacz_precision dummy remove <名前>|all
 * /tacz_precision dummy pose <名前> stand|crouch|crawl
 * /tacz_precision dummy move <名前> true|false  … 左右に往復（歩きの振りとラグ補正の確認用）
 * /tacz_precision dummy look <名前> <yaw> <pitch>
 * /tacz_precision dummy hold <名前>           … 自分のメインハンドの物をコピーして持たせる（銃の構えの確認用）
 * /tacz_precision lagtest <ms>                … 撃った人の ping に擬似遅延を足す（0 で解除）
 */
public final class PrecisionCommands {
    private static final SimpleCommandExceptionType NO_DUMMY =
            new SimpleCommandExceptionType(Component.literal("そのダミーはいません"));

    private PrecisionCommands() {
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    private static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("tacz_precision")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("dummy")
                        .then(Commands.literal("spawn")
                                .executes(ctx -> spawn(ctx, "Dummy"))
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .executes(ctx -> spawn(ctx, StringArgumentType.getString(ctx, "name")))))
                        .then(Commands.literal("remove")
                                .then(Commands.literal("all").executes(ctx -> {
                                    int n = DummyManager.removeAll(ctx.getSource().getServer());
                                    ctx.getSource().sendSuccess(() -> Component.literal("ダミーを " + n + " 体消しました"), true);
                                    return n;
                                }))
                                .then(dummyName().executes(ctx -> {
                                    String name = StringArgumentType.getString(ctx, "name");
                                    if (!DummyManager.remove(ctx.getSource().getServer(), name)) throw NO_DUMMY.create();
                                    ctx.getSource().sendSuccess(() -> Component.literal(name + " を消しました"), true);
                                    return 1;
                                })))
                        .then(Commands.literal("pose")
                                .then(dummyName()
                                        .then(Commands.literal("stand").executes(ctx -> pose(ctx, DummyPlayer.DummyPose.STAND)))
                                        .then(Commands.literal("crouch").executes(ctx -> pose(ctx, DummyPlayer.DummyPose.CROUCH)))
                                        .then(Commands.literal("crawl").executes(ctx -> pose(ctx, DummyPlayer.DummyPose.CRAWL)))))
                        .then(Commands.literal("move")
                                .then(dummyName()
                                        .then(Commands.literal("true").executes(ctx -> move(ctx, true)))
                                        .then(Commands.literal("false").executes(ctx -> move(ctx, false)))))
                        .then(Commands.literal("look")
                                .then(dummyName()
                                        .then(Commands.argument("yaw", FloatArgumentType.floatArg(-180.0F, 180.0F))
                                                .then(Commands.argument("pitch", FloatArgumentType.floatArg(-90.0F, 90.0F))
                                                        .executes(ctx -> {
                                                            DummyManager.look(dummy(ctx),
                                                                    FloatArgumentType.getFloat(ctx, "yaw"), FloatArgumentType.getFloat(ctx, "pitch"));
                                                            return 1;
                                                        })))))
                        .then(Commands.literal("hold")
                                .then(dummyName().executes(ctx -> {
                                    ServerPlayer self = ctx.getSource().getPlayerOrException();
                                    DummyManager.holdCopyOf(dummy(ctx), self);
                                    ctx.getSource().sendSuccess(() -> Component.literal("メインハンドの物を持たせました"), false);
                                    return 1;
                                }))))
                .then(Commands.literal("hitlog")
                        .then(Commands.literal("true").executes(ctx -> hitlog(ctx, true)))
                        .then(Commands.literal("false").executes(ctx -> hitlog(ctx, false))))
                .then(Commands.literal("lagtest")
                        .then(Commands.argument("ms", IntegerArgumentType.integer(0, 2000)).executes(ctx -> {
                            int ms = IntegerArgumentType.getInteger(ctx, "ms");
                            PlayerPoseTracker.simulatedPingMs = ms;
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "擬似遅延 " + ms + "ms（約 " + String.format("%.1f", ms / 50.0) + " tick 巻き戻し）"), true);
                            return 1;
                        }))));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> dummyName() {
        return Commands.argument("name", StringArgumentType.word())
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                        DummyManager.names().stream().map(n -> {
                            DummyPlayer p = DummyManager.get(n);
                            return p != null ? p.getGameProfile().getName() : n;
                        }), builder));
    }

    private static DummyPlayer dummy(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        DummyPlayer dummy = DummyManager.get(StringArgumentType.getString(ctx, "name"));
        if (dummy == null) throw NO_DUMMY.create();
        return dummy;
    }

    private static int spawn(CommandContext<CommandSourceStack> ctx, String name) throws CommandSyntaxException {
        if (name.length() > 16) {
            throw new SimpleCommandExceptionType(Component.literal("名前は16文字まで")).create();
        }
        CommandSourceStack src = ctx.getSource();
        Vec3 pos = src.getPosition();
        Vec2 rot = src.getRotation();
        DummyPlayer dummy = DummyManager.spawn(src.getServer(), name, src.getLevel(), pos, rot.y, 0.0F);
        if (dummy == null) {
            throw new SimpleCommandExceptionType(Component.literal("同じ名前のプレイヤーがいます")).create();
        }
        src.sendSuccess(() -> Component.literal("ダミー " + name + " を出しました"), true);
        return 1;
    }

    private static int hitlog(CommandContext<CommandSourceStack> ctx, boolean on) throws CommandSyntaxException {
        ServerPlayer self = ctx.getSource().getPlayerOrException();
        if (on) {
            com.ryouhei.taczprecision.compat.DamageHooks.HITLOG.add(self.getUUID());
        } else {
            com.ryouhei.taczprecision.compat.DamageHooks.HITLOG.remove(self.getUUID());
        }
        ctx.getSource().sendSuccess(() -> Component.literal("hitlog = " + on), false);
        return 1;
    }

    private static int pose(CommandContext<CommandSourceStack> ctx, DummyPlayer.DummyPose pose) throws CommandSyntaxException {
        DummyManager.setPose(dummy(ctx), pose);
        return 1;
    }

    private static int move(CommandContext<CommandSourceStack> ctx, boolean moving) throws CommandSyntaxException {
        DummyManager.setMoving(dummy(ctx), moving);
        return 1;
    }
}
