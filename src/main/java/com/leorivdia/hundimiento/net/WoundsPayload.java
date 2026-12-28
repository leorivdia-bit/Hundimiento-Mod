package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import it.unimi.dsi.fastutil.longs.Long2FloatMap;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** Bloques agrietados de un barco, para dibujarles las grietas: posicion en la parcela y gravedad de 0 a 100. */
public record WoundsPayload(UUID ship, long[] at, byte[] how) implements CustomPacketPayload {
    private static final int MAX = 20_000;
    public static final Type<WoundsPayload> TYPE = new Type<>(Hundimiento.id("danos"));

    public static WoundsPayload of(UUID ship, Long2FloatOpenHashMap wounds) {
        int n = Math.min(MAX, wounds.size()), i = 0;
        long[] at = new long[n];
        byte[] how = new byte[n];
        for (Long2FloatMap.Entry e : wounds.long2FloatEntrySet()) {
            if (i == n) break;
            at[i] = e.getLongKey();
            how[i++] = (byte) Math.round(e.getFloatValue() * 100);
        }
        return new WoundsPayload(ship, at, how);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, WoundsPayload> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeUUID(p.ship);
        buf.writeVarInt(p.at.length);
        for (int i = 0; i < p.at.length; i++) {
            buf.writeLong(p.at[i]);
            buf.writeByte(p.how[i]);
        }
    }, buf -> {
        UUID ship = buf.readUUID();
        int n = Math.max(0, Math.min(MAX, buf.readVarInt()));
        long[] at = new long[n];
        byte[] how = new byte[n];
        for (int i = 0; i < n; i++) {
            at[i] = buf.readLong();
            how[i] = buf.readByte();
        }
        return new WoundsPayload(ship, at, how);
    });

    @Override
    public Type<WoundsPayload> type() {
        return TYPE;
    }
}
