package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Lo que queda en la superficie donde se ha hundido un barco: tablas y, si llevaba maquinas, una mancha de aceite. Solo es dibujo. */
public record FlotsamPayload(double x, double y, double z, float radius, boolean oil, int fire, int[] blocks, int pieces, long seed) implements CustomPacketPayload {
    public static final Type<FlotsamPayload> TYPE = new Type<>(Hundimiento.id("restos"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FlotsamPayload> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
        buf.writeFloat(p.radius);
        buf.writeBoolean(p.oil);
        buf.writeVarInt(p.fire);
        buf.writeVarIntArray(p.blocks);
        buf.writeVarInt(p.pieces);
        buf.writeLong(p.seed);
    }, buf -> new FlotsamPayload(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readBoolean(), buf.readVarInt(), buf.readVarIntArray(16), Math.min(200, buf.readVarInt()), buf.readLong()));

    @Override
    public Type<FlotsamPayload> type() {
        return TYPE;
    }
}
