package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** El servidor pregunta si las dos mitades de un barco ya estan dibujadas; el jugador devuelve el mismo mensaje cuando lo estan. */
public record DrawnPayload(int ticket, UUID host, UUID guest) implements CustomPacketPayload {
    public static final Type<DrawnPayload> TYPE = new Type<>(Hundimiento.id("dibujado"));
    public static final StreamCodec<ByteBuf, DrawnPayload> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, DrawnPayload::ticket,
            UUIDUtil.STREAM_CODEC, DrawnPayload::host, UUIDUtil.STREAM_CODEC, DrawnPayload::guest, DrawnPayload::new);

    @Override
    public Type<DrawnPayload> type() {
        return TYPE;
    }
}
