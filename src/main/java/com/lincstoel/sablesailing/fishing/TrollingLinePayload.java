package com.lincstoel.sablesailing.fishing;

import com.lincstoel.sablesailing.SableSailing;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Tells clients how long the line of a bobber cast from a ship is, so that they tow it as the server does. */
public record TrollingLinePayload(int bobber, float length) implements CustomPacketPayload {
    public static final Type<TrollingLinePayload> TYPE = new Type<>(SableSailing.rl("trolling_line"));
    private static final StreamCodec<ByteBuf, TrollingLinePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, TrollingLinePayload::bobber, ByteBufCodecs.FLOAT, TrollingLinePayload::length,
            TrollingLinePayload::new);

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, CODEC,
                (payload, context) -> ClientTrollingLine.receive(payload.bobber, payload.length));
    }

    @Override
    public Type<TrollingLinePayload> type() {
        return TYPE;
    }
}
