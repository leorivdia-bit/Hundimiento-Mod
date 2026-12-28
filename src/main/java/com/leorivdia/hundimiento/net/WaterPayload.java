package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** Agua de cada sala y huecos por los que entra o sale, para dibujarlos. */
public record WaterPayload(UUID ship, int version, float[] water, Jet[] jets) implements CustomPacketPayload {
    public static final Type<WaterPayload> TYPE = new Type<>(Hundimiento.id("agua"));

    /**
     * Un hueco activo, en coordenadas de la rejilla del barco. La direccion apunta hacia donde va el agua;
     * room es la sala que la recibe (0 si va al mar) y air indica burbujas de aire saliendo.
     */
    public record Jet(float x, float y, float z, float ex, float ey, float ez, byte axis, byte dir,
                      int room, int from, float flow, float speed, float air, boolean crack) {
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, WaterPayload> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeUUID(p.ship);
        buf.writeVarInt(p.version);
        buf.writeVarInt(p.water.length);
        for (float w : p.water) buf.writeFloat(w);
        buf.writeVarInt(p.jets.length);
        for (Jet j : p.jets) {
            for (float f : new float[]{j.x, j.y, j.z, j.ex, j.ey, j.ez, j.flow, j.speed, j.air}) buf.writeFloat(f);
            buf.writeByte(j.axis);
            buf.writeByte(j.dir);
            buf.writeVarInt(j.room);
            buf.writeVarInt(j.from);
            buf.writeBoolean(j.crack);
        }
    }, buf -> {
        UUID ship = buf.readUUID();
        int version = buf.readVarInt();
        float[] water = new float[Math.min(buf.readVarInt(), 65536)];
        for (int i = 0; i < water.length; i++) water[i] = buf.readFloat();
        Jet[] jets = new Jet[Math.min(buf.readVarInt(), 1024)];
        for (int i = 0; i < jets.length; i++) {
            float[] f = new float[9];
            for (int k = 0; k < 9; k++) f[k] = buf.readFloat();
            byte axis = buf.readByte(), dir = buf.readByte();
            jets[i] = new Jet(f[0], f[1], f[2], f[3], f[4], f[5], axis, dir, buf.readVarInt(), buf.readVarInt(), f[6], f[7], f[8], buf.readBoolean());
        }
        return new WaterPayload(ship, version, water, jets);
    });

    @Override
    public Type<WaterPayload> type() {
        return TYPE;
    }
}
