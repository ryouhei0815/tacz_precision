package com.ryouhei.taczprecision.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * クライアント側の設定（config/tacz_precision-client.toml）。
 */
public final class PrecisionClientConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue DEBUG_RENDER;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        DEBUG_RENDER = b
                .comment("Draw each player's part hitboxes (OBB) as lines. For checking that they match the model.",
                        "Can also be toggled in game with /tacz_precision_debug.")
                .define("debugRender", false);
        SPEC = b.build();
    }

    private PrecisionClientConfig() {
    }
}
