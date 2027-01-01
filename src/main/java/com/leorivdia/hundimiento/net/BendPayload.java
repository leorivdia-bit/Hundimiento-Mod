package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.Curve;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** Como esta doblado un casco. */
public record BendPayload(UUID ship, Curve curve) implements CustomPacketPayload {
    public static final Type<BendPayload> TYPE = new Type<>(Hundimiento.id("doblez"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BendPayload> CODEC = StreamCodec.of((buf, p) -> {
        Curve c = p.curve;
        buf.writeUUID(p.ship);
        buf.writeBoolean(c.alongX);
        buf.writeInt(c.hinge);
        buf.writeByte(c.way);
        buf.writeByte(c.sense);
        buf.writeFloat(c.arc);
        buf.writeFloat(c.slope);
        buf.writeByteArray(c.moved);
        buf.writeFloat(c.turn);
        buf.writeByteArray(c.aside);
    }, buf -> new BendPayload(buf.readUUID(), new Curve(buf.readBoolean(), buf.readInt(), buf.readByte(), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readByteArray(2048), buf.readFloat(), buf.readByteArray(2048))));

    @Override
    public Type<BendPayload> type() {
        return TYPE;
    }
}
