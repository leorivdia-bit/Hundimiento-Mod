package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/**
 * Como va el gobierno de un barco: donde esta el timon, hacia donde queda la proa, lo que marca el telegrafo, lo que de verdad giran las maquinas, la pala y
 * donde esta la helice. captain es quien lo lleva, o -1. alive, si las maquinas funcionan; bite, la parte de la helice que esta en el agua.
 */
public record BridgePayload(UUID ship, long wheel, byte bow, byte order, float power, float rudder, boolean alive, float bite, int captain, float x, float y, float z, float top,
                            float pressure, float water, float minutes, byte trouble) implements CustomPacketPayload {
    public static final Type<BridgePayload> TYPE = new Type<>(Hundimiento.id("puente"));
    public static final StreamCodec<ByteBuf, BridgePayload> CODEC = StreamCodec.of((raw, p) -> {
        FriendlyByteBuf buf = new FriendlyByteBuf(raw);
        UUIDUtil.STREAM_CODEC.encode(raw, p.ship);
        buf.writeLong(p.wheel).writeByte(p.bow).writeByte(p.order).writeFloat(p.power).writeFloat(p.rudder).writeBoolean(p.alive).writeFloat(p.bite).writeInt(p.captain);
        buf.writeFloat(p.x).writeFloat(p.y).writeFloat(p.z).writeFloat(p.top).writeFloat(p.pressure).writeFloat(p.water).writeFloat(p.minutes).writeByte(p.trouble);
    }, raw -> {
        FriendlyByteBuf buf = new FriendlyByteBuf(raw);
        return new BridgePayload(UUIDUtil.STREAM_CODEC.decode(raw), buf.readLong(), buf.readByte(), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readFloat(), buf.readInt(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readByte());
    });

    @Override
    public Type<BridgePayload> type() {
        return TYPE;
    }
}
