package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** Como van las luces de un barco: encendidas, fallando o a oscuras. */
public record StatePayload(UUID ship, byte power) implements CustomPacketPayload {
    public static final Type<StatePayload> TYPE = new Type<>(Hundimiento.id("estado"));
    public static final StreamCodec<ByteBuf, StatePayload> CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, StatePayload::ship,
            ByteBufCodecs.BYTE, StatePayload::power, StatePayload::new);

    @Override
    public Type<StatePayload> type() {
        return TYPE;
    }
}
