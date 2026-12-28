package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** Forma de las salas de un barco, en uno o varios trozos. */
public record LayoutPayload(UUID ship, int version, int part, int parts, byte[] data) implements CustomPacketPayload {
    public static final int MAX_PART = 500_000;
    public static final Type<LayoutPayload> TYPE = new Type<>(Hundimiento.id("salas"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LayoutPayload> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeUUID(p.ship);
        buf.writeVarInt(p.version);
        buf.writeVarInt(p.part);
        buf.writeVarInt(p.parts);
        buf.writeByteArray(p.data);
    }, buf -> new LayoutPayload(buf.readUUID(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(MAX_PART)));

    @Override
    public Type<LayoutPayload> type() {
        return TYPE;
    }
}
