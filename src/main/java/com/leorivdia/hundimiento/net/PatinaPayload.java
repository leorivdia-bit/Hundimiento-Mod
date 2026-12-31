package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** Lo que lleva hundido un casco: age es la edad ya cumplida, de 0 a 1, y pace lo que envejece en cada tick. up es el lado del casco que mira hacia arriba. */
public record PatinaPayload(UUID ship, float age, float pace, byte up) implements CustomPacketPayload {
    public static final Type<PatinaPayload> TYPE = new Type<>(Hundimiento.id("edad"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PatinaPayload> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeUUID(p.ship);
        buf.writeFloat(p.age);
        buf.writeFloat(p.pace);
        buf.writeByte(p.up);
    }, buf -> new PatinaPayload(buf.readUUID(), buf.readFloat(), buf.readFloat(), buf.readByte()));

    @Override
    public Type<PatinaPayload> type() {
        return TYPE;
    }
}
