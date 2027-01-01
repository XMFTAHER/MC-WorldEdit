package com.alma.almaedit.network;

import com.alma.almaedit.AlmaEdit;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record SyncClipboardPreviewPayload(
        boolean hasClipboard,
        long offsetX,
        long offsetY,
        long offsetZ,
        int sizeX,
        int sizeY,
        int sizeZ
) implements CustomPacketPayload {
    public static final Type<SyncClipboardPreviewPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AlmaEdit.MOD_ID, "sync_clipboard_preview"));

    public static final StreamCodec<FriendlyByteBuf, SyncClipboardPreviewPayload> STREAM_CODEC =
            StreamCodec.of(SyncClipboardPreviewPayload::encode, SyncClipboardPreviewPayload::decode);

    public static final SyncClipboardPreviewPayload EMPTY =
            new SyncClipboardPreviewPayload(false, 0L, 0L, 0L, 0, 0, 0);

    private static void encode(FriendlyByteBuf buf, SyncClipboardPreviewPayload payload) {
        buf.writeBoolean(payload.hasClipboard);
        if (payload.hasClipboard) {
            buf.writeLong(payload.offsetX);
            buf.writeLong(payload.offsetY);
            buf.writeLong(payload.offsetZ);
            buf.writeVarInt(payload.sizeX);
            buf.writeVarInt(payload.sizeY);
            buf.writeVarInt(payload.sizeZ);
        }
    }

    private static SyncClipboardPreviewPayload decode(FriendlyByteBuf buf) {
        if (!buf.readBoolean()) {
            return EMPTY;
        }
        long ox = buf.readLong();
        long oy = buf.readLong();
        long oz = buf.readLong();
        int sx = buf.readVarInt();
        int sy = buf.readVarInt();
        int sz = buf.readVarInt();
        return new SyncClipboardPreviewPayload(true, ox, oy, oz, sx, sy, sz);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
