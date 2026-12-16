package com.lincstoel.sablesailing.wind;

import com.lincstoel.sablesailing.SableSailing;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Tells clients how the wind blows, for flags to point with. */
public record WindPayload(float heading, float speed) implements CustomPacketPayload {
    public static final Type<WindPayload> TYPE = new Type<>(SableSailing.rl("wind"));
    private static final StreamCodec<ByteBuf, WindPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, WindPayload::heading, ByteBufCodecs.FLOAT, WindPayload::speed, WindPayload::new);

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, CODEC,
                (payload, context) -> ClientWind.receive(payload.heading, payload.speed));
    }

    @Override
    public Type<WindPayload> type() {
        return TYPE;
    }
}
