package com.ryouhei.taczprecision.dummy;

import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.AttributeKey;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraftforge.network.NetworkConstants;
import org.jetbrains.annotations.Nullable;

/**
 * ダミープレイヤー用の、どこにもつながっていない接続。送るパケットはすべて捨てる。
 * Forge がチャンネルの属性を読むので、Netty の EmbeddedChannel を付けておく。
 */
public class DummyConnection extends Connection {
    private static final AttributeKey<String> FML_NETVERSION = AttributeKey.valueOf("fml:netversion");

    public DummyConnection() {
        super(PacketFlow.SERVERBOUND);
        // EmbeddedChannel はすぐ active になり、channelActive でこの接続にチャンネルが設定される
        EmbeddedChannel channel = new EmbeddedChannel(this);
        channel.attr(FML_NETVERSION).set(NetworkConstants.NETVERSION);
    }

    @Override
    public void send(Packet<?> packet) {
    }

    @Override
    public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
    }
}
