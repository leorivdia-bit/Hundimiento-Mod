package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Lo que se ve en la superficie cuando pasa algo debajo. blast: una explosion a esa altura (y) con el mar en top y potencia size. Si no, agua que hierve de
 * espuma por el aire que sube, con ese radio, durante unos ticks. Solo es dibujo.
 */
public record SeaPayload(boolean blast, double x, double y, double z, double top, float size, float strength, int life) implements CustomPacketPayload {
    public static final Type<SeaPayload> TYPE = new Type<>(Hundimiento.id("mar"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SeaPayload> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeBoolean(p.blast);
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
        buf.writeDouble(p.top);
        buf.writeFloat(p.size);
        buf.writeFloat(p.strength);
        buf.writeVarInt(p.life);
    }, buf -> new SeaPayload(buf.readBoolean(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), Math.min(80, buf.readFloat()), buf.readFloat(), Math.min(6000, buf.readVarInt())));

    @Override
    public Type<SeaPayload> type() {
        return TYPE;
    }
}
