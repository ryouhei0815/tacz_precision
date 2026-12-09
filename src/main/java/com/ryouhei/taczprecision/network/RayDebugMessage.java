package com.ryouhei.taczprecision.network;

import com.ryouhei.taczprecision.hitbox.BodyPart;
import com.ryouhei.taczprecision.hitbox.OrientedBox;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * サーバー → クライアント：ヒットスキャン1発分のデバッグ表示。
 * レイ（始点〜終点）、命中点、判定に使った（巻き戻し後の）部位の箱。
 */
public record RayDebugMessage(Vec3 start, Vec3 end, List<Hit> hits, List<OrientedBox> boxes) {
    /** @param part 部位の ordinal。プレイヤー以外（AABB 判定）は -1 */
    public record Hit(Vec3 pos, int part) {
    }

    static void encode(RayDebugMessage msg, FriendlyByteBuf buf) {
        writeVec(buf, msg.start);
        writeVec(buf, msg.end);
        buf.writeVarInt(msg.hits.size());
        for (Hit hit : msg.hits) {
            writeVec(buf, hit.pos);
            buf.writeByte(hit.part);
        }
        buf.writeVarInt(msg.boxes.size());
        for (OrientedBox box : msg.boxes) {
            buf.writeByte(box.part.ordinal());
            buf.writeDouble(box.cx);
            buf.writeDouble(box.cy);
            buf.writeDouble(box.cz);
            for (double[] axis : box.axes) {
                buf.writeFloat((float) axis[0]);
                buf.writeFloat((float) axis[1]);
                buf.writeFloat((float) axis[2]);
            }
            for (double h : box.half) {
                buf.writeFloat((float) h);
            }
        }
    }

    static RayDebugMessage decode(FriendlyByteBuf buf) {
        Vec3 start = readVec(buf);
        Vec3 end = readVec(buf);
        int hitCount = Math.min(buf.readVarInt(), 64);
        List<Hit> hits = new ArrayList<>(hitCount);
        for (int i = 0; i < hitCount; i++) {
            hits.add(new Hit(readVec(buf), buf.readByte()));
        }
        int boxCount = Math.min(buf.readVarInt(), 256);
        List<OrientedBox> boxes = new ArrayList<>(boxCount);
        BodyPart[] parts = BodyPart.values();
        for (int i = 0; i < boxCount; i++) {
            BodyPart part = parts[Math.floorMod(buf.readByte(), parts.length)];
            double cx = buf.readDouble(), cy = buf.readDouble(), cz = buf.readDouble();
            double[][] axes = new double[3][];
            for (int a = 0; a < 3; a++) {
                axes[a] = new double[]{buf.readFloat(), buf.readFloat(), buf.readFloat()};
            }
            double[] half = {buf.readFloat(), buf.readFloat(), buf.readFloat()};
            boxes.add(new OrientedBox(part, cx, cy, cz, axes, half));
        }
        return new RayDebugMessage(start, end, hits, boxes);
    }

    static void handle(RayDebugMessage msg, Supplier<NetworkEvent.Context> ctx) {
        PrecisionNetwork.receiveRay(msg);
    }

    private static void writeVec(FriendlyByteBuf buf, Vec3 v) {
        buf.writeDouble(v.x);
        buf.writeDouble(v.y);
        buf.writeDouble(v.z);
    }

    private static Vec3 readVec(FriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }
}
