package com.ryouhei.taczprecision.compat;

import com.ryouhei.taczprecision.config.PrecisionConfig;
import com.ryouhei.taczprecision.hitbox.BodyPart;
import com.ryouhei.taczprecision.hitbox.PlayerPoseTracker;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 部位ごとのダメージ倍率。
 * EntityKineticBullet#onHitEntity の間だけ「どの弾がどの部位に当たったか」を覚えておき、
 * その中で発生する EntityHurtByGunEvent.Pre の基礎ダメージに倍率を掛ける。
 * <p>
 * /tacz_precision hitlog を有効にした人には、命中のたびに部位とダメージをチャットで知らせる。
 */
public final class DamageHooks {
    @Nullable
    private static Entity currentBullet;
    @Nullable
    private static BodyPart currentPart;
    private static float currentMultiplier = 1.0F;

    /** hitlog を有効にしているプレイヤー */
    public static final Set<UUID> HITLOG = new HashSet<>();

    private DamageHooks() {
    }

    public static void begin(Entity bullet, @Nullable BodyPart part) {
        currentBullet = bullet;
        currentPart = part;
        currentMultiplier = 1.0F;
    }

    public static void end(Entity bullet) {
        if (currentBullet == bullet) {
            currentBullet = null;
            currentPart = null;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onHurtPre(EntityHurtByGunEvent.Pre event) {
        if (event.getLogicalSide() != LogicalSide.SERVER) return;
        BodyPart part = currentPart;
        if (part == null || event.getBullet() != currentBullet) return;
        float multiplier = PrecisionConfig.multiplier(part);
        currentMultiplier = multiplier;
        if (multiplier != 1.0F) {
            event.setBaseAmount(event.getBaseAmount() * multiplier);
        }
    }

    /** 他の MOD の変更も済んだ最後に、hitlog を出す */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHurtPreLog(EntityHurtByGunEvent.Pre event) {
        if (event.getLogicalSide() != LogicalSide.SERVER || event.isCanceled()) return;
        if (!(event.getAttacker() instanceof ServerPlayer shooter) || !HITLOG.contains(shooter.getUUID())) return;
        Entity hurt = event.getHurtEntity();
        if (hurt == null) return;

        boolean partHit = event.getBullet() == currentBullet && currentPart != null;
        String where = partHit ? partName(currentPart) : "AABB";
        float base = event.getBaseAmount();
        float total = event.isHeadShot() ? base * event.getHeadshotMultiplier() : base;
        double distance = shooter.getEyePosition().distanceTo(hurt.position().add(0, hurt.getBbHeight() / 2.0, 0));
        String path = HitscanHandler.isRunning() ? "レイ" : "弾";

        StringBuilder sb = new StringBuilder();
        sb.append(hurt.getName().getString()).append(" ").append(where);
        if (event.isHeadShot()) sb.append("(HS)");
        sb.append(String.format(" %.1fダメ", total));
        sb.append(String.format("  [基礎%.1f", base));
        if (partHit && currentMultiplier != 1.0F) sb.append(String.format("=部位×%.2f", currentMultiplier));
        if (event.isHeadShot()) sb.append(String.format(" HS×%.2f", event.getHeadshotMultiplier()));
        sb.append(String.format("] %.1fm %s", distance, path));
        if (hurt instanceof Player target) {
            double rewind = PlayerPoseTracker.rewindTicksFor(shooter, target);
            if (rewind > 0) sb.append(String.format(" 巻き戻し%.1ftick", rewind));
        }
        ChatFormatting color = !partHit ? ChatFormatting.GRAY
                : currentPart == BodyPart.HEAD ? ChatFormatting.RED
                : currentPart == BodyPart.BODY ? ChatFormatting.YELLOW : ChatFormatting.AQUA;
        shooter.sendSystemMessage(Component.literal(sb.toString()).withStyle(color));
    }

    private static String partName(BodyPart part) {
        return switch (part) {
            case HEAD -> "頭";
            case BODY -> "胴";
            case RIGHT_ARM -> "右腕";
            case LEFT_ARM -> "左腕";
            case RIGHT_LEG -> "右脚";
            case LEFT_LEG -> "左脚";
        };
    }
}
