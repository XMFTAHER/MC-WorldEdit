package com.alma.almaedit.selection;

import com.alma.almaedit.edit.EditClipboard;
import com.alma.almaedit.edit.EditHistory;
import com.alma.almaedit.edit.EditResult;
import com.alma.almaedit.edit.RegionEditor;
import com.alma.almaedit.edit.SelectionSize;
import com.alma.almaedit.edit.ServerLevelBlockAccess;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Optional;

final class SelectionCommands {
    private SelectionCommands() {
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("/wand").executes(SelectionCommands::giveWand));
        dispatcher.register(Commands.literal("/pos1").executes(context -> setPosition(context, true)));
        dispatcher.register(Commands.literal("/pos2").executes(context -> setPosition(context, false)));
        dispatcher.register(Commands.literal("/size").executes(SelectionCommands::showSize));
        dispatcher.register(Commands.literal("/set")
                .then(Commands.argument("block", StringArgumentType.greedyString())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                ServerLevelBlockAccess.supportedBlockSuggestions(), builder))
                        .executes(SelectionCommands::fillSelection)));
        dispatcher.register(Commands.literal("/replace")
                .then(Commands.argument("from", ResourceLocationArgument.id())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                ServerLevelBlockAccess.supportedBlockSuggestions(), builder))
                        .then(Commands.argument("to", ResourceLocationArgument.id())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                        ServerLevelBlockAccess.supportedBlockSuggestions(), builder))
                                .executes(SelectionCommands::replaceSelection))));
        dispatcher.register(Commands.literal("/undo").executes(SelectionCommands::undoEdit));
        dispatcher.register(Commands.literal("/redo").executes(SelectionCommands::redoEdit));
        dispatcher.register(Commands.literal("/copy").executes(SelectionCommands::copySelection));
        dispatcher.register(Commands.literal("/paste").executes(SelectionCommands::pasteSelection));
        dispatcher.register(Commands.literal("/selvis")
                .executes(SelectionCommands::toggleSelectionVisibility)
                .then(Commands.literal("on").executes(context -> setSelectionVisibility(context, true)))
                .then(Commands.literal("off").executes(context -> setSelectionVisibility(context, false))));
    }

    private static int giveWand(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        var inventory = player.getInventory();
        int slot = SelectionWand.findWand(inventory);
        if (slot >= 0) {
            Component location = slot == Inventory.SLOT_OFFHAND
                    ? Component.translatable("command.almaedit.wand.offhand")
                    : Component.translatable("command.almaedit.wand.slot", slot + 1);
            source.sendFailure(Component.translatable("command.almaedit.wand.already_have", location));
            return 0;
        }
        return switch (SelectionWand.giveWand(player)) {
            case GIVEN -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.wand.given"), false);
                yield 1;
            }
            case INVENTORY_FULL -> {
                source.sendFailure(Component.translatable("command.almaedit.wand.inventory_full"));
                yield 0;
            }
        };
    }

    private static int setPosition(CommandContext<CommandSourceStack> context, boolean first) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        SelectionEvents.selectCorner(player, player.blockPosition(), first,
                message -> source.sendSuccess(() -> message, false));
        return 1;
    }

    private static int showSize(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requireUnpublishedEditor(source);
        if (player == null) {
            return 0;
        }
        Selection selection = SelectionEvents.getSelection(player);
        SelectionSize size = SelectionSize.of(selection);
        return switch (size.status()) {
            case MISSING_BOTH -> {
                source.sendFailure(Component.translatable("command.almaedit.size.missing_both"));
                yield 0;
            }
            case MISSING_FIRST -> {
                Selection.Point p2 = size.second();
                source.sendFailure(Component.translatable("command.almaedit.size.missing_first", p2.x(), p2.y(), p2.z()));
                yield 0;
            }
            case MISSING_SECOND -> {
                Selection.Point p1 = size.first();
                source.sendFailure(Component.translatable("command.almaedit.size.missing_second", p1.x(), p1.y(), p1.z()));
                yield 0;
            }
            case OVERFLOW -> {
                Selection.Point p1 = size.first();
                Selection.Point p2 = size.second();
                source.sendFailure(Component.translatable("command.almaedit.size.overflow",
                        p1.x(), p1.y(), p1.z(), p2.x(), p2.y(), p2.z(),
                        size.sizeX(), size.sizeY(), size.sizeZ()));
                yield 0;
            }
            case COMPLETE -> {
                Selection.Point p1 = size.first();
                Selection.Point p2 = size.second();
                source.sendSuccess(() -> Component.translatable("command.almaedit.size.complete",
                        p1.x(), p1.y(), p1.z(), p2.x(), p2.y(), p2.z(),
                        size.sizeX(), size.sizeY(), size.sizeZ(), size.volume()), false);
                yield 1;
            }
        };
    }

    private static int fillSelection(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requireUnpublishedEditor(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        String rawBlock = StringArgumentType.getString(context, "block");
        Optional<ServerLevelBlockAccess.ResolvedBlock> parsed = ServerLevelBlockAccess.resolveBlock(rawBlock);
        if (parsed.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.set.unsupported_block", rawBlock.trim()));
            return 0;
        }

        ServerLevelBlockAccess.ResolvedBlock targetBlock = parsed.get();
        Selection selection = SelectionEvents.getSelection(player);
        EditHistory<BlockState> history = SelectionEvents.getEditHistory(server);
        String dimensionId = player.serverLevel().dimension().location().toString();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());

        EditResult<BlockState> result = RegionEditor.fill(
                selection,
                targetBlock.state(),
                world,
                history,
                player.getUUID(),
                dimensionId
        );

        return switch (result.status()) {
            case SUCCESS -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.set.success",
                        result.changedCount(), targetBlock.fullId(), result.selectionVolume()), false);
                yield result.changedCount();
            }
            case NO_OP -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.set.no_op",
                        result.selectionVolume(), targetBlock.fullId()), false);
                yield 1;
            }
            default -> reportEditFailure(source, selection, result, "command.almaedit.set.unsupported_source");
        };
    }

    // ResourceLocation normalizes an empty namespace (":stone") to "minecraft:stone".
    // Check the typed form against the allowlist before converting it to a block state.
    private static String rawBlockId(CommandContext<CommandSourceStack> context, String name) {
        for (var node : context.getNodes()) {
            if (node.getNode().getName().equals(name)) {
                return node.getRange().get(context.getInput());
            }
        }
        throw new IllegalArgumentException("Missing parsed block argument: " + name);
    }

    private static int replaceSelection(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requireUnpublishedEditor(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        String fromId = rawBlockId(context, "from");
        Optional<ServerLevelBlockAccess.ResolvedBlock> parsedFrom = ServerLevelBlockAccess.resolveBlock(fromId);
        if (parsedFrom.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.replace.unsupported_source_block", fromId));
            return 0;
        }
        String toId = rawBlockId(context, "to");
        Optional<ServerLevelBlockAccess.ResolvedBlock> parsedTo = ServerLevelBlockAccess.resolveBlock(toId);
        if (parsedTo.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.replace.unsupported_target_block", toId));
            return 0;
        }

        ServerLevelBlockAccess.ResolvedBlock sourceBlock = parsedFrom.get();
        ServerLevelBlockAccess.ResolvedBlock targetBlock = parsedTo.get();
        Selection selection = SelectionEvents.getSelection(player);
        EditHistory<BlockState> history = SelectionEvents.getEditHistory(server);
        String dimensionId = player.serverLevel().dimension().location().toString();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());

        EditResult<BlockState> result = RegionEditor.replace(
                selection,
                sourceBlock.state(),
                targetBlock.state(),
                world,
                history,
                player.getUUID(),
                dimensionId
        );

        return switch (result.status()) {
            case SUCCESS -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.replace.success",
                        result.changedCount(), sourceBlock.fullId(), targetBlock.fullId(), result.selectionVolume()), false);
                yield result.changedCount();
            }
            case NO_MATCH -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.replace.no_match",
                        sourceBlock.fullId(), result.selectionVolume()), false);
                yield 1;
            }
            case NO_OP -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.replace.no_op",
                        targetBlock.fullId(), result.selectionVolume()), false);
                yield 1;
            }
            default -> reportEditFailure(source, selection, result, "command.almaedit.replace.unsupported_source");
        };
    }

    private static int reportEditFailure(CommandSourceStack source, Selection selection,
                                         EditResult<BlockState> result, String unsupportedKey) {
        return switch (result.status()) {
            case INCOMPLETE_SELECTION -> {
                reportIncompleteSelection(source, selection);
                yield 0;
            }
            case VOLUME_EXCEEDED -> {
                if (result.volumeOverflow()) {
                    source.sendFailure(Component.translatable("command.almaedit.set.volume_overflow",
                            RegionEditor.MAX_VOLUME));
                } else {
                    source.sendFailure(Component.translatable("command.almaedit.set.volume_exceeded",
                            result.selectionVolume(), RegionEditor.MAX_VOLUME));
                }
                yield 0;
            }
            case INACCESSIBLE -> {
                Selection.Point p = result.failedPoint();
                source.sendFailure(Component.translatable("command.almaedit.edit.inaccessible", p.x(), p.y(), p.z()));
                yield 0;
            }
            case UNSUPPORTED_SOURCE -> {
                Selection.Point p = result.failedPoint();
                source.sendFailure(Component.translatable(unsupportedKey, p.x(), p.y(), p.z()));
                yield 0;
            }
            case WRITE_FAILED_ROLLED_BACK -> {
                Selection.Point p = result.failedPoint();
                source.sendFailure(Component.translatable("command.almaedit.edit.write_failed_rolled_back", p.x(), p.y(), p.z()));
                yield 0;
            }
            case WRITE_FAILED_ROLLBACK_INCOMPLETE -> {
                Selection.Point p = result.failedPoint();
                source.sendFailure(Component.translatable("command.almaedit.edit.write_failed_rollback_incomplete",
                        p.x(), p.y(), p.z(), result.rollbackFailures()));
                yield 0;
            }
            default -> throw new IllegalStateException("Unexpected edit result: " + result.status());
        };
    }

    private static int undoEdit(CommandContext<CommandSourceStack> context) {
        return replayHistoryEdit(context, true);
    }

    private static int redoEdit(CommandContext<CommandSourceStack> context) {
        return replayHistoryEdit(context, false);
    }

    private static int replayHistoryEdit(CommandContext<CommandSourceStack> context, boolean undoDirection) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requireUnpublishedEditor(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        EditHistory<BlockState> history = SelectionEvents.getEditHistory(server);
        String dimensionId = player.serverLevel().dimension().location().toString();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());

        EditResult<BlockState> result = undoDirection
                ? RegionEditor.undo(world, history, player.getUUID(), dimensionId)
                : RegionEditor.redo(world, history, player.getUUID(), dimensionId);
        String prefix = undoDirection ? "command.almaedit.undo." : "command.almaedit.redo.";
        return switch (result.status()) {
            case SUCCESS -> {
                source.sendSuccess(() -> Component.translatable(prefix + "success",
                        result.changedCount()), false);
                yield result.changedCount();
            }
            case NO_HISTORY -> {
                source.sendFailure(Component.translatable(prefix + "no_history"));
                yield 0;
            }
            case INACCESSIBLE -> {
                Selection.Point p = result.failedPoint();
                source.sendFailure(Component.translatable("command.almaedit.edit.inaccessible", p.x(), p.y(), p.z()));
                yield 0;
            }
            case CONFLICT -> {
                Selection.Point p = result.failedPoint();
                source.sendFailure(Component.translatable(prefix + "conflict",
                        result.conflictCount(), p.x(), p.y(), p.z()));
                yield 0;
            }
            case WRITE_FAILED_ROLLED_BACK -> {
                Selection.Point p = result.failedPoint();
                source.sendFailure(Component.translatable("command.almaedit.edit.write_failed_rolled_back", p.x(), p.y(), p.z()));
                yield 0;
            }
            case WRITE_FAILED_ROLLBACK_INCOMPLETE -> {
                Selection.Point p = result.failedPoint();
                source.sendFailure(Component.translatable("command.almaedit.edit.write_failed_rollback_incomplete",
                        p.x(), p.y(), p.z(), result.rollbackFailures()));
                yield 0;
            }
            case NO_OP, NO_MATCH, NO_CLIPBOARD, INCOMPLETE_SELECTION, VOLUME_EXCEEDED, UNSUPPORTED_SOURCE -> 0;
        };
    }

    private static int copySelection(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requireUnpublishedEditor(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        Selection selection = SelectionEvents.getSelection(player);
        BlockPos feet = player.blockPosition();
        Selection.Point origin = new Selection.Point(feet.getX(), feet.getY(), feet.getZ());
        EditClipboard<BlockState> clipboard = SelectionEvents.getEditClipboard(server);
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());

        EditResult<BlockState> result = RegionEditor.copy(selection, origin, world, clipboard, player.getUUID());
        return switch (result.status()) {
            case SUCCESS -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.copy.success",
                        result.changedCount()), false);
                yield result.changedCount();
            }
            case INCOMPLETE_SELECTION -> {
                reportIncompleteSelection(source, selection);
                yield 0;
            }
            case VOLUME_EXCEEDED -> {
                if (result.volumeOverflow()) {
                    source.sendFailure(Component.translatable("command.almaedit.set.volume_overflow",
                            RegionEditor.MAX_VOLUME));
                } else {
                    source.sendFailure(Component.translatable("command.almaedit.set.volume_exceeded",
                            result.selectionVolume(), RegionEditor.MAX_VOLUME));
                }
                yield 0;
            }
            case INACCESSIBLE -> {
                Selection.Point p = result.failedPoint();
                source.sendFailure(Component.translatable("command.almaedit.edit.inaccessible", p.x(), p.y(), p.z()));
                yield 0;
            }
            case UNSUPPORTED_SOURCE -> {
                Selection.Point p = result.failedPoint();
                source.sendFailure(Component.translatable("command.almaedit.copy.unsupported_source", p.x(), p.y(), p.z()));
                yield 0;
            }
            default -> throw new IllegalStateException("Unexpected copy result: " + result.status());
        };
    }

    private static int pasteSelection(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requireUnpublishedEditor(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        BlockPos feet = player.blockPosition();
        Selection.Point pasteOrigin = new Selection.Point(feet.getX(), feet.getY(), feet.getZ());
        EditClipboard<BlockState> clipboard = SelectionEvents.getEditClipboard(server);
        EditHistory<BlockState> history = SelectionEvents.getEditHistory(server);
        String dimensionId = player.serverLevel().dimension().location().toString();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());

        EditResult<BlockState> result = RegionEditor.paste(
                pasteOrigin, world, clipboard, history, player.getUUID(), dimensionId);
        return switch (result.status()) {
            case SUCCESS -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.paste.success",
                        result.changedCount(), result.selectionVolume()), false);
                yield result.changedCount();
            }
            case NO_CLIPBOARD -> {
                source.sendFailure(Component.translatable("command.almaedit.paste.no_clipboard"));
                yield 0;
            }
            case NO_OP -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.paste.no_op",
                        result.selectionVolume()), false);
                yield 1;
            }
            case VOLUME_EXCEEDED -> {
                source.sendFailure(Component.translatable("command.almaedit.set.volume_exceeded",
                        result.selectionVolume(), RegionEditor.MAX_VOLUME));
                yield 0;
            }
            case INACCESSIBLE -> {
                Selection.Point p = result.failedPoint();
                source.sendFailure(Component.translatable("command.almaedit.edit.inaccessible", p.x(), p.y(), p.z()));
                yield 0;
            }
            case UNSUPPORTED_SOURCE -> {
                Selection.Point p = result.failedPoint();
                source.sendFailure(Component.translatable("command.almaedit.paste.unsupported_target", p.x(), p.y(), p.z()));
                yield 0;
            }
            case WRITE_FAILED_ROLLED_BACK -> {
                Selection.Point p = result.failedPoint();
                source.sendFailure(Component.translatable("command.almaedit.edit.write_failed_rolled_back", p.x(), p.y(), p.z()));
                yield 0;
            }
            case WRITE_FAILED_ROLLBACK_INCOMPLETE -> {
                Selection.Point p = result.failedPoint();
                source.sendFailure(Component.translatable("command.almaedit.edit.write_failed_rollback_incomplete",
                        p.x(), p.y(), p.z(), result.rollbackFailures()));
                yield 0;
            }
            default -> throw new IllegalStateException("Unexpected paste result: " + result.status());
        };
    }

    private static int toggleSelectionVisibility(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        boolean visible = SelectionEvents.toggleSelectionVisible(player);
        sendVisibilityFeedback(source, visible);
        return 1;
    }

    private static int setSelectionVisibility(CommandContext<CommandSourceStack> context, boolean visible) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        SelectionEvents.setSelectionVisible(player, visible);
        sendVisibilityFeedback(source, visible);
        return 1;
    }

    private static void sendVisibilityFeedback(CommandSourceStack source, boolean visible) {
        String key = visible ? "command.almaedit.selvis.shown" : "command.almaedit.selvis.hidden";
        source.sendSuccess(() -> Component.translatable(key), false);
    }

    private static void reportIncompleteSelection(CommandSourceStack source, Selection selection) {
        SelectionSize size = SelectionSize.of(selection);
        switch (size.status()) {
            case MISSING_BOTH -> source.sendFailure(Component.translatable("command.almaedit.size.missing_both"));
            case MISSING_FIRST -> {
                Selection.Point p2 = size.second();
                source.sendFailure(Component.translatable("command.almaedit.size.missing_first", p2.x(), p2.y(), p2.z()));
            }
            case MISSING_SECOND -> {
                Selection.Point p1 = size.first();
                source.sendFailure(Component.translatable("command.almaedit.size.missing_second", p1.x(), p1.y(), p1.z()));
            }
            case COMPLETE, OVERFLOW -> {
            }
        }
    }

    /** Gate for //size, //set, //replace, //undo, //redo, //copy and //paste: permitted owner of a world that is not open to LAN. */
    private static ServerPlayer requireUnpublishedEditor(CommandSourceStack source) {
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return null;
        }
        MinecraftServer server = player.getServer();
        if (server == null || server.isPublished()) {
            source.sendFailure(Component.translatable("command.almaedit.edit.lan_published"));
            return null;
        }
        return player;
    }

    private static ServerPlayer requirePermittedPlayer(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.translatable("command.almaedit.player_only"));
            return null;
        }
        if (!SelectionEvents.hasSelectionPermission(player)) {
            source.sendFailure(SelectionEvents.noPermissionMessage());
            return null;
        }
        return player;
    }
}
