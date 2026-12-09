package com.ryouhei.taczprecision;

import com.ryouhei.taczprecision.command.PrecisionCommands;
import com.ryouhei.taczprecision.compat.DamageHooks;
import com.ryouhei.taczprecision.config.PrecisionClientConfig;
import com.ryouhei.taczprecision.config.PrecisionConfig;
import com.ryouhei.taczprecision.dummy.DummyManager;
import com.ryouhei.taczprecision.hitbox.PlayerPoseTracker;
import com.ryouhei.taczprecision.network.PrecisionNetwork;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;

@Mod(TaczPrecision.MOD_ID)
public class TaczPrecision {
    public static final String MOD_ID = "tacz_precision";

    public TaczPrecision() {
        ModLoadingContext ctx = ModLoadingContext.get();
        ctx.registerConfig(ModConfig.Type.SERVER, PrecisionConfig.SPEC);   // tacz_precision-server.toml
        ctx.registerConfig(ModConfig.Type.CLIENT, PrecisionClientConfig.SPEC); // tacz_precision-client.toml

        PrecisionGameRules.init();
        PrecisionNetwork.init();

        MinecraftForge.EVENT_BUS.register(PlayerPoseTracker.class);
        MinecraftForge.EVENT_BUS.register(DamageHooks.class);
        MinecraftForge.EVENT_BUS.register(PrecisionNetwork.class);
        MinecraftForge.EVENT_BUS.register(PrecisionCommands.class);
        MinecraftForge.EVENT_BUS.register(DummyManager.class);
        // クライアント専用の処理は client.ClientEvents（@EventBusSubscriber(Dist.CLIENT)）で登録
    }
}
