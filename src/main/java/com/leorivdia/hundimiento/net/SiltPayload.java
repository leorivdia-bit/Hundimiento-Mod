package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Una bocanada de sedimento levantada del fondo: donde, hacia donde va, su color y lo grande que es. Solo es dibujo. */
public record SiltPayload(double x, double y, double z, float vx, float vy, float vz, float spread, float size, int color, int count) implements CustomPacketPayload {
    public static final Type<SiltPayload> TYPE = new Type<>(Hundimiento.id("sedimento"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SiltPayload> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
        buf.writeFloat(p.vx);
        buf.writeFloat(p.vy);
        buf.writeFloat(p.vz);
        buf.writeFloat(p.spread);
        buf.writeFloat(p.size);
        buf.writeInt(p.color);
        buf.writeVarInt(p.count);
    }, buf -> new SiltPayload(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), Math.min(12, buf.readFloat()), buf.readInt(), Math.min(40, buf.readVarInt())));

    @Override
    public Type<SiltPayload> type() {
        return TYPE;
    }
}
