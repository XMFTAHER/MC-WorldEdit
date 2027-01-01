package com.alma.almaedit.selection;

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
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class SelectionEvents {
    private static final double BLOCK_INTERACTION_TOLERANCE = 1.0;
    private static final Map<MinecraftServer, SelectionSession> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<MinecraftServer, EditHistory<BlockState>> EDIT_HISTORIES = new ConcurrentHashMap<>();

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
