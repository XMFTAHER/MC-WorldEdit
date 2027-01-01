package com.alma.almaedit.network;

import com.alma.almaedit.AlmaEdit;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record SyncOverlayStatePayload(boolean visible, boolean depthTest) implements CustomPacketPayload {
    public static final Type<SyncOverlayStatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AlmaEdit.MOD_ID, "sync_overlay_state"));

    public static final StreamCodec<FriendlyByteBuf, SyncOverlayStatePayload> STREAM_CODEC =
            StreamCodec.of(SyncOverlayStatePayload::encode, SyncOverlayStatePayload::decode);

    private static void encode(FriendlyByteBuf buf, SyncOverlayStatePayload payload) {
        buf.writeBoolean(payload.visible);
        buf.writeBoolean(payload.depthTest);
    }

    private static SyncOverlayStatePayload decode(FriendlyByteBuf buf) {
        return new SyncOverlayStatePayload(buf.readBoolean(), buf.readBoolean());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
