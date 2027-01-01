package com.alma.almaedit.selection;

import com.alma.almaedit.edit.EditClipboard;
import com.alma.almaedit.edit.EditHistory;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class SelectionEvents {
    private static final double BLOCK_INTERACTION_TOLERANCE = 1.0;
    private static final Map<MinecraftServer, SelectionSession> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<MinecraftServer, EditHistory<BlockState>> EDIT_HISTORIES = new ConcurrentHashMap<>();
    private static final Map<MinecraftServer, EditClipboard<BlockState>> CLIPBOARDS = new ConcurrentHashMap<>();
    private static final Map<MinecraftServer, Map<UUID, Boolean>> VISIBILITY = new ConcurrentHashMap<>();

    public record OverlaySnapshot(Selection selection, boolean visible) {
        public static final OverlaySnapshot HIDDEN = new OverlaySnapshot(Selection.empty(), false);
    }

    private SelectionEvents() {
    }

    public static void register(IEventBus bus) {
        bus.addListener(SelectionEvents::onRegisterCommands);
        bus.addListener(SelectionEvents::onLeftClickBlock);
        bus.addListener(SelectionEvents::onRightClickBlock);
        bus.addListener(SelectionEvents::onPlayerLoggedOut);
        bus.addListener(SelectionEvents::onServerStopping);
        bus.addListener(SelectionEvents::onServerStopped);
    }

    static boolean hasSelectionPermission(ServerPlayer player) {
        return isLocalOwner(player) && player.hasPermissions(2);
    }

    private static boolean isLocalOwner(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        return server != null && server.isSingleplayer() && server.isSingleplayerOwner(player.getGameProfile());
    }

    static Component noPermissionMessage() {
        return Component.translatable("message.almaedit.no_permission");
    }

    static Selection getSelection(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return Selection.empty();
        }
        SelectionSession session = SESSIONS.get(server);
        if (session == null) {
            return Selection.empty();
        }
        String dimensionId = player.serverLevel().dimension().location().toString();
        return session.get(player.getUUID(), dimensionId);
    }

    static EditHistory<BlockState> getEditHistory(MinecraftServer server) {
        return EDIT_HISTORIES.computeIfAbsent(server, ignored -> new EditHistory<>());
    }

    static EditClipboard<BlockState> getEditClipboard(MinecraftServer server) {
        return CLIPBOARDS.computeIfAbsent(server, ignored -> new EditClipboard<>());
    }

    static SelectionBounds getLocalClipboardPreviewBounds(MinecraftServer server, UUID playerId, Selection.Point pasteOrigin) {
        if (server == null || playerId == null || pasteOrigin == null) {
            return null;
        }
        EditClipboard<BlockState> clipboard = CLIPBOARDS.get(server);
        if (clipboard == null) {
            return null;
        }
        return clipboard.get(playerId)
                .map(entry -> entry.targetBoundsAt(pasteOrigin))
                .orElse(null);
    }

    static boolean setSelectionVisible(ServerPlayer player, boolean visible) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        VISIBILITY.computeIfAbsent(server, ignored -> new ConcurrentHashMap<>())
                .put(player.getUUID(), visible);
        return visible;
    }

    static boolean toggleSelectionVisible(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        Map<UUID, Boolean> byPlayer = VISIBILITY.computeIfAbsent(server, ignored -> new ConcurrentHashMap<>());
        boolean next = !byPlayer.getOrDefault(player.getUUID(), true);
        byPlayer.put(player.getUUID(), next);
        return next;
    }

    /**
     * Read-only snapshot query for the local client overlay. Never mutates server state
     * and never touches {@link ServerPlayer} or {@code ServerLevel}.
     */
    static OverlaySnapshot getLocalOverlaySnapshot(MinecraftServer server, UUID playerId, String dimensionId) {
        if (server == null || playerId == null || dimensionId == null) {
            return OverlaySnapshot.HIDDEN;
        }
        Map<UUID, Boolean> byPlayer = VISIBILITY.get(server);
        if (byPlayer != null && !byPlayer.getOrDefault(playerId, true)) {
            return OverlaySnapshot.HIDDEN;
        }
        SelectionSession session = SESSIONS.get(server);
        if (session == null) {
            return new OverlaySnapshot(Selection.empty(), true);
        }
        return new OverlaySnapshot(session.get(playerId, dimensionId), true);
    }

    static void selectCorner(ServerPlayer player, BlockPos pos, boolean first, Consumer<Component> feedback) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        String dimensionId = player.serverLevel().dimension().location().toString();
        SelectionSession session = SESSIONS.computeIfAbsent(server, ignored -> new SelectionSession());
        Selection.Point point = new Selection.Point(pos.getX(), pos.getY(), pos.getZ());
        Selection current = session.get(player.getUUID(), dimensionId);
        Selection updated = first ? current.withFirst(point) : current.withSecond(point);
        session.set(player.getUUID(), dimensionId, updated);
        feedback.accept(formatSelectionFeedback(updated, point, first));
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        if (event.getCommandSelection() == Commands.CommandSelection.INTEGRATED) {
            SelectionCommands.register(event.getDispatcher());
        }
    }

    private static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (!usesMainHandWand(event)) {
            return;
        }
        event.setCanceled(true);
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START) {
            return;
        }
        if (!player.canInteractWithBlock(event.getPos(), BLOCK_INTERACTION_TOLERANCE)) {
            return;
        }
        if (!hasSelectionPermission(player)) {
            sendError(player, noPermissionMessage());
            return;
        }
        selectCorner(player, event.getPos(), true, player::sendSystemMessage);
    }

    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!usesMainHandWand(event)) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND
                || !player.canInteractWithBlock(event.getPos(), BLOCK_INTERACTION_TOLERANCE)) {
            return;
        }
        if (!hasSelectionPermission(player)) {
            sendError(player, noPermissionMessage());
            return;
        }
        selectCorner(player, event.getPos(), false, player::sendSystemMessage);
    }

    private static boolean usesMainHandWand(PlayerInteractEvent event) {
        return SelectionWand.isWand(event.getEntity().getMainHandItem())
                && event.getEntity() instanceof ServerPlayer player && isLocalOwner(player);
    }

    private static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        SelectionSession session = SESSIONS.get(server);
        if (session != null) {
            session.remove(player.getUUID());
        }
        EditHistory<BlockState> history = EDIT_HISTORIES.get(server);
        if (history != null) {
            history.removePlayer(player.getUUID());
        }
        EditClipboard<BlockState> clipboard = CLIPBOARDS.get(server);
        if (clipboard != null) {
            clipboard.removePlayer(player.getUUID());
        }
        Map<UUID, Boolean> visibility = VISIBILITY.get(server);
        if (visibility != null) {
            visibility.remove(player.getUUID());
        }
    }

    private static void onServerStopping(ServerStoppingEvent event) {
        clearServerSession(event.getServer());
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        clearServerSession(event.getServer());
    }

    private static void clearServerSession(MinecraftServer server) {
        SelectionSession session = SESSIONS.remove(server);
        if (session != null) {
            session.clear();
        }
        EditHistory<BlockState> history = EDIT_HISTORIES.remove(server);
        if (history != null) {
            history.clear();
        }
        EditClipboard<BlockState> clipboard = CLIPBOARDS.remove(server);
        if (clipboard != null) {
            clipboard.clear();
        }
        Map<UUID, Boolean> visibility = VISIBILITY.remove(server);
        if (visibility != null) {
            visibility.clear();
        }
    }

    private static void sendError(ServerPlayer player, Component message) {
        player.sendSystemMessage(message.copy().withStyle(ChatFormatting.RED));
    }

    private static Component formatSelectionFeedback(Selection selection, Selection.Point point, boolean first) {
        if (!selection.isComplete()) {
            String key = first ? "message.almaedit.selection.pos1_set" : "message.almaedit.selection.pos2_set";
            return Component.translatable(key, point.x(), point.y(), point.z());
        }
        long sizeX = selection.sizeX();
        long sizeY = selection.sizeY();
        long sizeZ = selection.sizeZ();
        try {
            long volume = selection.volume();
            String key = first ? "message.almaedit.selection.pos1_complete" : "message.almaedit.selection.pos2_complete";
            return Component.translatable(key, point.x(), point.y(), point.z(), sizeX, sizeY, sizeZ, volume);
        } catch (ArithmeticException overflow) {
            String key = first ? "message.almaedit.selection.pos1_overflow" : "message.almaedit.selection.pos2_overflow";
            return Component.translatable(key, point.x(), point.y(), point.z(), sizeX, sizeY, sizeZ);
        }
    }
}
