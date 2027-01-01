package com.alma.almaedit.network;

import com.alma.almaedit.AlmaEdit;
import com.alma.almaedit.geometry.SelectionShapeType;
import com.alma.almaedit.selection.Selection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

public record SyncSelectionPayload(
        String dimensionId,
        SelectionShapeType shapeType,
        Selection selection,
        List<Selection.Point> polyPoints,
        int undoCount,
        int redoCount
) implements CustomPacketPayload {
    public static final Type<SyncSelectionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AlmaEdit.MOD_ID, "sync_selection"));

    public static final StreamCodec<FriendlyByteBuf, SyncSelectionPayload> STREAM_CODEC =
            StreamCodec.of(SyncSelectionPayload::encode, SyncSelectionPayload::decode);

    private static void encode(FriendlyByteBuf buf, SyncSelectionPayload payload) {
        buf.writeUtf(payload.dimensionId, 256);
        buf.writeVarInt(payload.shapeType.ordinal());
        Selection sel = payload.selection;
        buf.writeBoolean(sel.first() != null);
        if (sel.first() != null) {
            buf.writeInt(sel.first().x());
            buf.writeInt(sel.first().y());
            buf.writeInt(sel.first().z());
        }
        buf.writeBoolean(sel.second() != null);
        if (sel.second() != null) {
            buf.writeInt(sel.second().x());
            buf.writeInt(sel.second().y());
            buf.writeInt(sel.second().z());
        }
        buf.writeVarInt(payload.polyPoints.size());
        for (Selection.Point pt : payload.polyPoints) {
            buf.writeInt(pt.x());
            buf.writeInt(pt.y());
            buf.writeInt(pt.z());
        }
        buf.writeVarInt(payload.undoCount);
        buf.writeVarInt(payload.redoCount);
    }

    private static SyncSelectionPayload decode(FriendlyByteBuf buf) {
        String dim = buf.readUtf(256);
        int shapeOrd = buf.readVarInt();
        SelectionShapeType[] shapes = SelectionShapeType.values();
        SelectionShapeType shape = (shapeOrd >= 0 && shapeOrd < shapes.length) ? shapes[shapeOrd] : SelectionShapeType.CUBOID;
        Selection.Point first = buf.readBoolean() ? new Selection.Point(buf.readInt(), buf.readInt(), buf.readInt()) : null;
        Selection.Point second = buf.readBoolean() ? new Selection.Point(buf.readInt(), buf.readInt(), buf.readInt()) : null;
        int polyCount = Math.max(0, Math.min(256, buf.readVarInt()));
        List<Selection.Point> poly = new ArrayList<>(polyCount);
        for (int i = 0; i < polyCount; i++) {
            poly.add(new Selection.Point(buf.readInt(), buf.readInt(), buf.readInt()));
        }
        int undo = buf.readVarInt();
        int redo = buf.readVarInt();
        return new SyncSelectionPayload(dim, shape, new Selection(first, second), List.copyOf(poly), undo, redo);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
