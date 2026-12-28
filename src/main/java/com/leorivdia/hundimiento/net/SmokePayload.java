package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** Humo que hay en cada sala de un barco, de 0 a 255. La version es la de la forma de las salas. */
public record SmokePayload(UUID ship, int version, byte[] thick) implements CustomPacketPayload {
    public static final Type<SmokePayload> TYPE = new Type<>(Hundimiento.id("humo"));
    public static final StreamCodec<ByteBuf, SmokePayload> CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, SmokePayload::ship,
            ByteBufCodecs.VAR_INT, SmokePayload::version, ByteBufCodecs.byteArray(70_000), SmokePayload::thick, SmokePayload::new);

    @Override
    public Type<SmokePayload> type() {
        return TYPE;
    }
}
