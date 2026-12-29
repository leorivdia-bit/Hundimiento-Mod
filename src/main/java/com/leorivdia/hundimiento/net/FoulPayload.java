package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** Lo sucio que lleva el casco un barco a flote, de 0 a 1, y el plano de su linea de flotacion en la parcela: normal hacia arriba y distancia desde el centro. */
public record FoulPayload(UUID ship, float amount, float nx, float ny, float nz, float level) implements CustomPacketPayload {
    public static final Type<FoulPayload> TYPE = new Type<>(Hundimiento.id("suciedad"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FoulPayload> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeUUID(p.ship);
        buf.writeFloat(p.amount);
        buf.writeFloat(p.nx);
        buf.writeFloat(p.ny);
        buf.writeFloat(p.nz);
        buf.writeFloat(p.level);
    }, buf -> new FoulPayload(buf.readUUID(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat()));

    @Override
    public Type<FoulPayload> type() {
        return TYPE;
    }
}
