package com.ryouhei.taczprecision.config;

import com.ryouhei.taczprecision.hitbox.BodyPart;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * サーバー側の設定（serverconfig/tacz_precision-server.toml）。
 */
public final class PrecisionConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLE_PLAYER_PART_HITBOX;
    public static final ForgeConfigSpec.DoubleValue RAY_RADIUS;

    public static final ForgeConfigSpec.BooleanValue ENABLE_RAYCAST;
    public static final ForgeConfigSpec.DoubleValue RAYCAST_SPEED_THRESHOLD;
    public static final ForgeConfigSpec.DoubleValue RAYCAST_MAX_DISTANCE;
    public static final ForgeConfigSpec.BooleanValue EXCLUDE_EXPLOSIVE;

    public static final ForgeConfigSpec.DoubleValue HEAD_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue BODY_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue ARM_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue LEG_MULTIPLIER;

    public static final ForgeConfigSpec.BooleanValue ENABLE_LAG_COMPENSATION;
    public static final ForgeConfigSpec.IntValue LAG_COMPENSATION_MAX_TICKS;
    public static final ForgeConfigSpec.DoubleValue INTERPOLATION_TICKS;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.push("hitbox");
        ENABLE_PLAYER_PART_HITBOX = b
                .comment("Use per-limb oriented boxes (head/body/arms/legs) instead of the AABB when a TACZ bullet hits a player.",
                        "Other entities keep TACZ's normal AABB hitbox.")
                .define("enablePlayerPartHitbox", true);
        RAY_RADIUS = b
                .comment("Bullet thickness (radius, blocks) when testing the part hitboxes: each box is grown by this much on every side.",
                        "Applies to both raycast and normal bullets, players only. Blocks and other entities still use a thin line.",
                        "0 = thin line, same as TACZ's own entity hit test. 0.03125 = half the width of TACZ's bullet entity (0.0625).")
                .defineInRange("rayRadius", 0.0, 0.0, 1.0);
        b.pop();

        b.push("raycast");
        ENABLE_RAYCAST = b
                .comment("Resolve fast bullets instantly with a raycast (hitscan) on their first server tick.")
                .define("enableRaycast", true);
        RAYCAST_SPEED_THRESHOLD = b
                .comment("Bullets at or above this speed use the raycast. Same unit as the gun data 'speed' (m/s = blocks per second),",
                        "measured after attachments and TACZ's global bullet speed modifier.")
                .defineInRange("raycastSpeedThreshold", 200.0, 0.0, 100000.0);
        RAYCAST_MAX_DISTANCE = b
                .comment("Maximum raycast length in blocks. The ray is also limited by the bullet's own range (speed, friction and life).")
                .defineInRange("raycastMaxDistance", 256.0, 1.0, 2048.0);
        EXCLUDE_EXPLOSIVE = b
                .comment("Never raycast explosive bullets (rockets, grenades), whatever their speed.")
                .define("excludeExplosive", true);
        b.pop();

        b.push("damage");
        b.comment("Damage multipliers per body part, applied to the base damage before TACZ's headshot multiplier.");
        HEAD_MULTIPLIER = b.defineInRange("head", 1.0, 0.0, 100.0);
        BODY_MULTIPLIER = b.defineInRange("body", 1.0, 0.0, 100.0);
        ARM_MULTIPLIER = b.defineInRange("arm", 0.8, 0.0, 100.0);
        LEG_MULTIPLIER = b.defineInRange("leg", 0.8, 0.0, 100.0);
        b.pop();

        b.push("lagCompensation");
        ENABLE_LAG_COMPENSATION = b
                .comment("Rewind target players by the shooter's ping when testing the part hitboxes.",
                        "For players, this replaces TACZ's own hitbox latency fix (server_hitbox_latency_fix), so the two are never applied together.")
                .define("enableLagCompensation", true);
        LAG_COMPENSATION_MAX_TICKS = b
                .comment("How many ticks of player poses are recorded, and the most a target can be rewound.")
                .defineInRange("lagCompensationMaxTicks", 20, 0, 100);
        INTERPOLATION_TICKS = b
                .comment("Extra ticks to rewind on top of the ping, for the client's display delay of other players.",
                        "Clients draw other players a few ticks behind the server: position updates are interpolated over 3 ticks,",
                        "so on average the model on screen is about 2.5 ticks behind the server's latest position.")
                .defineInRange("interpolationTicks", 2.5, 0.0, 10.0);
        b.pop();

        SPEC = b.build();
    }

    private PrecisionConfig() {
    }

    public static boolean partHitboxEnabled() {
        return SPEC.isLoaded() && ENABLE_PLAYER_PART_HITBOX.get();
    }

    public static double rayRadius() {
        return SPEC.isLoaded() ? RAY_RADIUS.get() : 0.0;
    }

    public static boolean raycastEnabled() {
        return SPEC.isLoaded() && ENABLE_RAYCAST.get();
    }

    public static int maxRewindTicks() {
        return SPEC.isLoaded() ? LAG_COMPENSATION_MAX_TICKS.get() : 20;
    }

    public static double interpolationTicks() {
        return SPEC.isLoaded() ? INTERPOLATION_TICKS.get() : 2.5;
    }

    public static float multiplier(BodyPart part) {
        if (!SPEC.isLoaded()) return 1.0F;
        return switch (part) {
            case HEAD -> HEAD_MULTIPLIER.get().floatValue();
            case BODY -> BODY_MULTIPLIER.get().floatValue();
            case RIGHT_ARM, LEFT_ARM -> ARM_MULTIPLIER.get().floatValue();
            case RIGHT_LEG, LEFT_LEG -> LEG_MULTIPLIER.get().floatValue();
        };
    }
}
