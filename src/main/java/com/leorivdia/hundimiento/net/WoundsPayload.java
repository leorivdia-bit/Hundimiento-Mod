package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/**
 * Los danos de los bloques de un barco, para dibujarlos: posicion en la parcela, gravedad de 0 a 100 (o -1 si ya no tiene ninguno) y la huella del golpe,
 * como la guarda Traces. smears es el color, de los del mapa, de la pintura que le ha dejado lo que lo rozo, o 0. Si whole es falso solo viene lo que ha cambiado desde la vez anterior.
 */
public record WoundsPayload(UUID ship, boolean whole, long[] at, byte[] how, int[] marks, byte[] smears) implements CustomPacketPayload {
    public static final int MAX = 40_000;
    public static final Type<WoundsPayload> TYPE = new Type<>(Hundimiento.id("danos"));

    public static final StreamCodec<RegistryFriendlyByteBuf, WoundsPayload> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeUUID(p.ship);
        buf.writeBoolean(p.whole);
        buf.writeVarInt(p.at.length);
        for (int i = 0; i < p.at.length; i++) {
            buf.writeLong(p.at[i]);
            buf.writeByte(p.how[i]);
            buf.writeInt(p.marks[i]);
            buf.writeByte(p.smears[i]);
        }
    }, buf -> {
        UUID ship = buf.readUUID();
        boolean whole = buf.readBoolean();
        int n = Math.max(0, Math.min(MAX, buf.readVarInt()));
        long[] at = new long[n];
        byte[] how = new byte[n];
        int[] marks = new int[n];
        byte[] smears = new byte[n];
        for (int i = 0; i < n; i++) {
            at[i] = buf.readLong();
            how[i] = buf.readByte();
            marks[i] = buf.readInt();
            smears[i] = buf.readByte();
        }
        return new WoundsPayload(ship, whole, at, how, marks, smears);
    });

    @Override
    public Type<WoundsPayload> type() {
        return TYPE;
    }
}
