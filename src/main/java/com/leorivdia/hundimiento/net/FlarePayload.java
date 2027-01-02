package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Una lengua de fuego que sale por un hueco: de donde, hacia donde y con que fuerza. Con la direccion a cero, una bola de fuego. Solo es dibujo. */
public record FlarePayload(double x, double y, double z, float dx, float dy, float dz, float force) implements CustomPacketPayload {
    public static final Type<FlarePayload> TYPE = new Type<>(Hundimiento.id("llamarada"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FlarePayload> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
        buf.writeFloat(p.dx);
        buf.writeFloat(p.dy);
        buf.writeFloat(p.dz);
        buf.writeFloat(p.force);
    }, buf -> new FlarePayload(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat(), Math.min(6, buf.readFloat())));

    @Override
    public Type<FlarePayload> type() {
        return TYPE;
    }
}
