package com.leorivdia.hundimiento.net;

import com.leorivdia.hundimiento.Hundimiento;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Lo que hace quien lleva el timon: la orden del telegrafo, de -3 a 3, hacia donde quiere la pala, de -1 a 1, y si toca la bocina. */
public record HelmPayload(boolean leave, byte order, float rudder, boolean horn) implements CustomPacketPayload {
    public static final Type<HelmPayload> TYPE = new Type<>(Hundimiento.id("mando"));
    public static final StreamCodec<ByteBuf, HelmPayload> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, HelmPayload::leave, ByteBufCodecs.BYTE, HelmPayload::order,
            ByteBufCodecs.FLOAT, HelmPayload::rudder, ByteBufCodecs.BOOL, HelmPayload::horn, HelmPayload::new);

    @Override
    public Type<HelmPayload> type() {
        return TYPE;
    }
}
