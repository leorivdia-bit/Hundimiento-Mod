package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** Numeros del cuadro de control de averias, y donde esta el barco en el mundo. outcome: 0 sin pronostico, 1 aguanta, 2 se hunde en esos segundos, 3 mas alla de lo que se puede calcular. */
public record PanelPayload(UUID ship, float inflow, float strain, byte outcome, float seconds, float speed, float falling, byte flags, float x, float y, float z) implements CustomPacketPayload {
    public static final byte FIRE = 1, NO_POWER = 2, LOCKED = 4, BENDING = 8, SUNK = 16;
    public static final Type<PanelPayload> TYPE = new Type<>(Hundimiento.id("panel"));
    public static final StreamCodec<ByteBuf, PanelPayload> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeLong(p.ship.getMostSignificantBits());
        buf.writeLong(p.ship.getLeastSignificantBits());
        buf.writeFloat(p.inflow);
        buf.writeFloat(p.strain);
        buf.writeByte(p.outcome);
        buf.writeFloat(p.seconds);
        buf.writeFloat(p.speed);
        buf.writeFloat(p.falling);
        buf.writeByte(p.flags);
        buf.writeFloat(p.x);
        buf.writeFloat(p.y);
        buf.writeFloat(p.z);
    }, buf -> new PanelPayload(new UUID(buf.readLong(), buf.readLong()), buf.readFloat(), buf.readFloat(), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readFloat()));

    @Override
    public Type<PanelPayload> type() {
        return TYPE;
    }
}
