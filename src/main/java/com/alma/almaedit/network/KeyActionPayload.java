package com.alma.almaedit.network;

import com.alma.almaedit.AlmaEdit;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record KeyActionPayload(Action action) implements CustomPacketPayload {
    public enum Action {
        UNDO,
        REDO,
        TOGGLE_SELVIS,
        SCROLL_EXPAND_POS,
        SCROLL_EXPAND_NEG,
        SCROLL_SHIFT_POS,
        SCROLL_SHIFT_NEG
    }

    public static final Type<KeyActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AlmaEdit.MOD_ID, "key_action"));

    public static final StreamCodec<FriendlyByteBuf, KeyActionPayload> STREAM_CODEC =
            StreamCodec.of(KeyActionPayload::encode, KeyActionPayload::decode);

    private static void encode(FriendlyByteBuf buf, KeyActionPayload payload) {
        buf.writeVarInt(payload.action.ordinal());
    }

    private static KeyActionPayload decode(FriendlyByteBuf buf) {
        int ord = buf.readVarInt();
        Action[] values = Action.values();
        Action act = (ord >= 0 && ord < values.length) ? values[ord] : Action.TOGGLE_SELVIS;
        return new KeyActionPayload(act);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
