package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** Como se ha deformado la chapa de un casco: las deformaciones a partir de la numero from, tal como las guarda Strain. */
public record StrainPayload(UUID ship, int from, byte[] data) implements CustomPacketPayload {
    public static final Type<StrainPayload> TYPE = new Type<>(Hundimiento.id("deformacion"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StrainPayload> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeUUID(p.ship);
        buf.writeVarInt(p.from);
        buf.writeByteArray(p.data);
    }, buf -> new StrainPayload(buf.readUUID(), buf.readVarInt(), buf.readByteArray(1 << 20)));

    @Override
    public Type<StrainPayload> type() {
        return TYPE;
    }
}
