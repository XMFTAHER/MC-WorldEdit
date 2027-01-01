package com.alma.almaedit.network;

import com.alma.almaedit.selection.SelectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class AlmaEditNetwork {
    public static final String PROTOCOL_VERSION = "1";

    private AlmaEditNetwork() {
    }

    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION);

        registrar.playToClient(
                SyncSelectionPayload.TYPE,
                SyncSelectionPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientEditState.applySelection(
                        payload.dimensionId(),
                        payload.shapeType(),
                        payload.selection(),
                        payload.polyPoints(),
                        payload.undoCount(),
                        payload.redoCount()
                ))
        );

        registrar.playToClient(
                SyncClipboardPreviewPayload.TYPE,
                SyncClipboardPreviewPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientEditState.applyClipboardPreview(
                        payload.hasClipboard()
                                ? new ClientEditState.ClipboardPreview(
                                        payload.offsetX(), payload.offsetY(), payload.offsetZ(),
                                        payload.sizeX(), payload.sizeY(), payload.sizeZ())
                                : null
                ))
        );

        registrar.playToClient(
                SyncOverlayStatePayload.TYPE,
                SyncOverlayStatePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        ClientEditState.applyOverlayState(payload.visible(), payload.depthTest()))
        );

        registrar.playToServer(
                KeyActionPayload.TYPE,
                KeyActionPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        SelectionEvents.handleKeyAction(serverPlayer, payload.action());
                    }
                })
        );
    }

    public static void sendSelection(ServerPlayer player, SyncSelectionPayload payload) {
        if (player.connection != null) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    public static void sendClipboardPreview(ServerPlayer player, SyncClipboardPreviewPayload payload) {
        if (player.connection != null) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    public static void sendOverlayState(ServerPlayer player, SyncOverlayStatePayload payload) {
        if (player.connection != null) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }
}
