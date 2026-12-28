package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** El servidor pregunta si ya esta dibujado todo lo que ha mandado; el jugador devuelve el mismo numero cuando lo esta. */
public record DrawnPayload(int ticket) implements CustomPacketPayload {
    public static final Type<DrawnPayload> TYPE = new Type<>(Hundimiento.id("dibujado"));
    public static final StreamCodec<ByteBuf, DrawnPayload> CODEC = ByteBufCodecs.VAR_INT.map(DrawnPayload::new, DrawnPayload::ticket);

    @Override
    public Type<DrawnPayload> type() {
        return TYPE;
    }
}
