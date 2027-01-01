package com.alma.almaedit.selection;

import com.alma.almaedit.async.EditJob;
import com.alma.almaedit.config.AlmaEditConfig;
import com.alma.almaedit.edit.BlockSnapshot;
import com.alma.almaedit.edit.ClipboardEntry;
import com.alma.almaedit.edit.EditClipboard;
import com.alma.almaedit.edit.EditHistory;
import com.alma.almaedit.edit.EditResult;
import com.alma.almaedit.edit.PasteOptions;
import com.alma.almaedit.edit.RegionEditor;
import com.alma.almaedit.edit.SelectionSize;
import com.alma.almaedit.edit.ServerLevelBlockAccess;
import com.alma.almaedit.geometry.BresenhamLine;
import com.alma.almaedit.geometry.BrushSession;
import com.alma.almaedit.geometry.CylinderShape;
import com.alma.almaedit.geometry.PyramidShape;
import com.alma.almaedit.geometry.RegionShape;
import com.alma.almaedit.geometry.RegionShapes;
import com.alma.almaedit.geometry.SelectionShapeType;
import com.alma.almaedit.geometry.SphereShape;
import com.alma.almaedit.pattern.BlockMask;
import com.alma.almaedit.pattern.BlockPattern;
import com.alma.almaedit.pattern.BlockPatternResolver;
import com.alma.almaedit.schematic.SchematicCodec;
import com.alma.almaedit.schematic.SchematicNameValidator;
import com.alma.almaedit.schematic.SchematicStorage;
import com.alma.almaedit.server.AlmaEditAudit;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;

final class SelectionCommands {
    private static final List<String> DIRECTION_SUGGESTIONS =
            List.of("north", "south", "east", "west", "up", "down");
    private static final List<String> SHAPE_SUGGESTIONS =
            List.of("cuboid", "sphere", "cyl", "poly");
    private static final List<String> ROTATION_SUGGESTIONS =
            List.of("90", "180", "270", "-90");
    private static final List<String> PASTE_FLAG_SUGGESTIONS =
            List.of("-a", "-o", "-ao");
    private static final int MAX_DISTR_LINES = 10;

    private SelectionCommands() {
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // ---- M1: Selection & Info ----
        dispatcher.register(Commands.literal("/wand").executes(SelectionCommands::giveWand));

        dispatcher.register(Commands.literal("/pos1")
                .executes(ctx -> setPosition(ctx, true, null))
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(ctx -> setPosition(ctx, true, BlockPosArgument.getBlockPos(ctx, "pos")))));

        dispatcher.register(Commands.literal("/pos2")
                .executes(ctx -> setPosition(ctx, false, null))
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(ctx -> setPosition(ctx, false, BlockPosArgument.getBlockPos(ctx, "pos")))));

        dispatcher.register(Commands.literal("/desel").executes(SelectionCommands::deselect));
        dispatcher.register(Commands.literal("/size").executes(SelectionCommands::showSize));

        dispatcher.register(Commands.literal("/expand")
                .then(Commands.literal("vert").executes(SelectionCommands::expandVert))
                .then(Commands.argument("amount", IntegerArgumentType.integer())
                        .executes(ctx -> transformSelection(ctx, TransformOp.EXPAND, IntegerArgumentType.getInteger(ctx, "amount"), null))
                        .then(Commands.argument("direction", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(DIRECTION_SUGGESTIONS, b))
                                .executes(ctx -> transformSelection(ctx, TransformOp.EXPAND,
                                        IntegerArgumentType.getInteger(ctx, "amount"),
                                        StringArgumentType.getString(ctx, "direction"))))));

        dispatcher.register(Commands.literal("/contract")
                .then(Commands.argument("amount", IntegerArgumentType.integer())
                        .executes(ctx -> transformSelection(ctx, TransformOp.CONTRACT, IntegerArgumentType.getInteger(ctx, "amount"), null))
                        .then(Commands.argument("direction", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(DIRECTION_SUGGESTIONS, b))
                                .executes(ctx -> transformSelection(ctx, TransformOp.CONTRACT,
                                        IntegerArgumentType.getInteger(ctx, "amount"),
                                        StringArgumentType.getString(ctx, "direction"))))));

        dispatcher.register(Commands.literal("/shift")
                .then(Commands.argument("amount", IntegerArgumentType.integer())
                        .executes(ctx -> transformSelection(ctx, TransformOp.SHIFT, IntegerArgumentType.getInteger(ctx, "amount"), null))
                        .then(Commands.argument("direction", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(DIRECTION_SUGGESTIONS, b))
                                .executes(ctx -> transformSelection(ctx, TransformOp.SHIFT,
                                        IntegerArgumentType.getInteger(ctx, "amount"),
                                        StringArgumentType.getString(ctx, "direction"))))));

        dispatcher.register(Commands.literal("/count")
                .then(Commands.argument("mask", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> suggestBlocks(b))
                        .executes(SelectionCommands::countBlocks)));

        dispatcher.register(Commands.literal("/distr").executes(SelectionCommands::showDistribution));

        // ---- M4: Set & Replace with Patterns / Masks ----
        dispatcher.register(Commands.literal("/set")
                .then(Commands.argument("pattern", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> suggestBlocks(b))
                        .executes(SelectionCommands::fillSelection)));

        dispatcher.register(Commands.literal("/replace")
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .suggests(SelectionCommands::suggestTwoArgBlocks)
                        .executes(SelectionCommands::replaceSelection)));

        // ---- M2: Clipboard, Rotate, Flip, Cut, Paste Options ----
        dispatcher.register(Commands.literal("/copy").executes(SelectionCommands::copySelection));
        dispatcher.register(Commands.literal("/cut").executes(SelectionCommands::cutSelection));

        dispatcher.register(Commands.literal("/paste")
                .executes(ctx -> pasteSelection(ctx, ""))
                .then(Commands.argument("flags", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(PASTE_FLAG_SUGGESTIONS, b))
                        .executes(ctx -> pasteSelection(ctx, StringArgumentType.getString(ctx, "flags")))));

        dispatcher.register(Commands.literal("/rotate")
                .then(Commands.argument("degrees", IntegerArgumentType.integer())
                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(ROTATION_SUGGESTIONS, b))
                        .executes(SelectionCommands::rotateClipboard)));

        dispatcher.register(Commands.literal("/flip")
                .executes(ctx -> flipClipboard(ctx, null))
                .then(Commands.argument("direction", StringArgumentType.word())
                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(DIRECTION_SUGGESTIONS, b))
                        .executes(ctx -> flipClipboard(ctx, StringArgumentType.getString(ctx, "direction")))));

        // ---- M3: Schematics ----
        dispatcher.register(Commands.literal("/schem")
                .then(Commands.literal("save")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(SelectionCommands::saveSchematic)))
                .then(Commands.literal("load")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests(SelectionCommands::suggestSchematics)
                                .executes(SelectionCommands::loadSchematic)))
                .then(Commands.literal("list")
                        .executes(SelectionCommands::listSchematics))
                .then(Commands.literal("delete")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests(SelectionCommands::suggestSchematics)
                                .executes(SelectionCommands::deleteSchematic))));

        // ---- M5: Region Builders, Geometry, Terrain & Brushes ----
        dispatcher.register(Commands.literal("/walls")
                .then(Commands.argument("pattern", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> suggestBlocks(b))
                        .executes(ctx -> fillBoundaryShape(ctx, true))));

        dispatcher.register(Commands.literal("/outline")
                .then(Commands.argument("pattern", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> suggestBlocks(b))
                        .executes(ctx -> fillBoundaryShape(ctx, false))));

        dispatcher.register(Commands.literal("/faces")
                .then(Commands.argument("pattern", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> suggestBlocks(b))
                        .executes(ctx -> fillBoundaryShape(ctx, false))));

        dispatcher.register(Commands.literal("/stack")
                .then(Commands.argument("count", IntegerArgumentType.integer(1, 256))
                        .executes(ctx -> stackSelection(ctx, IntegerArgumentType.getInteger(ctx, "count"), null))
                        .then(Commands.argument("direction", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(DIRECTION_SUGGESTIONS, b))
                                .executes(ctx -> stackSelection(ctx, IntegerArgumentType.getInteger(ctx, "count"),
                                        StringArgumentType.getString(ctx, "direction"))))));

        dispatcher.register(Commands.literal("/move")
                .then(Commands.argument("distance", IntegerArgumentType.integer(-1024, 1024))
                        .executes(ctx -> moveSelection(ctx, IntegerArgumentType.getInteger(ctx, "distance"), null))
                        .then(Commands.argument("direction", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(DIRECTION_SUGGESTIONS, b))
                                .executes(ctx -> moveSelection(ctx, IntegerArgumentType.getInteger(ctx, "distance"),
                                        StringArgumentType.getString(ctx, "direction"))))));

        dispatcher.register(Commands.literal("/sphere")
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> suggestBlocks(b))
                        .executes(ctx -> generateSphere(ctx, false))));

        dispatcher.register(Commands.literal("/hsphere")
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> suggestBlocks(b))
                        .executes(ctx -> generateSphere(ctx, true))));

        dispatcher.register(Commands.literal("/cyl")
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> suggestBlocks(b))
                        .executes(ctx -> generateCylinder(ctx, false))));

        dispatcher.register(Commands.literal("/hcyl")
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> suggestBlocks(b))
                        .executes(ctx -> generateCylinder(ctx, true))));

        dispatcher.register(Commands.literal("/pyramid")
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> suggestBlocks(b))
                        .executes(ctx -> generatePyramid(ctx, false))));

        dispatcher.register(Commands.literal("/hpyramid")
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> suggestBlocks(b))
                        .executes(ctx -> generatePyramid(ctx, true))));

        dispatcher.register(Commands.literal("/line")
                .then(Commands.argument("pattern", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> suggestBlocks(b))
                        .executes(SelectionCommands::generateLine)));

        dispatcher.register(Commands.literal("/overlay")
                .then(Commands.argument("pattern", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> suggestBlocks(b))
                        .executes(SelectionCommands::overlaySelection)));

        dispatcher.register(Commands.literal("/smooth")
                .executes(ctx -> smoothSelection(ctx, 1))
                .then(Commands.argument("iterations", IntegerArgumentType.integer(1, 10))
                        .executes(ctx -> smoothSelection(ctx, IntegerArgumentType.getInteger(ctx, "iterations")))));

        dispatcher.register(Commands.literal("/brush")
                .then(Commands.literal("none").executes(SelectionCommands::unbindBrush))
                .then(Commands.literal("sphere")
                        .then(Commands.argument("args", StringArgumentType.greedyString())
                                .suggests((ctx, b) -> suggestBlocks(b))
                                .executes(ctx -> bindBrush(ctx, BrushSession.BrushType.SPHERE))))
                .then(Commands.literal("cyl")
                        .then(Commands.argument("args", StringArgumentType.greedyString())
                                .suggests((ctx, b) -> suggestBlocks(b))
                                .executes(ctx -> bindBrush(ctx, BrushSession.BrushType.CYLINDER))))
                .then(Commands.literal("smooth")
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 16))
                                .executes(ctx -> bindSmoothBrush(ctx, IntegerArgumentType.getInteger(ctx, "radius"), 1))
                                .then(Commands.argument("iterations", IntegerArgumentType.integer(1, 10))
                                        .executes(ctx -> bindSmoothBrush(ctx,
                                                IntegerArgumentType.getInteger(ctx, "radius"),
                                                IntegerArgumentType.getInteger(ctx, "iterations")))))));

        dispatcher.register(Commands.literal("/sel")
                .then(Commands.argument("shape", StringArgumentType.word())
                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(SHAPE_SUGGESTIONS, b))
                        .executes(SelectionCommands::setSelectionShape)));

        // ---- History & Overlay & Cancel ----
        dispatcher.register(Commands.literal("/undo").executes(SelectionCommands::undoEdit));
        dispatcher.register(Commands.literal("/redo").executes(SelectionCommands::redoEdit));
        dispatcher.register(Commands.literal("/cancel").executes(SelectionCommands::cancelAsyncJob));

        dispatcher.register(Commands.literal("/selvis")
                .executes(SelectionCommands::toggleSelectionVisibility)
                .then(Commands.literal("on").executes(ctx -> setSelectionVisibility(ctx, true)))
                .then(Commands.literal("off").executes(ctx -> setSelectionVisibility(ctx, false)))
                .then(Commands.literal("depth")
                        .executes(SelectionCommands::toggleDepthTest)
                        .then(Commands.literal("on").executes(ctx -> setDepthTest(ctx, true)))
                        .then(Commands.literal("off").executes(ctx -> setDepthTest(ctx, false)))));
    }

    // ---- Suggestion Helpers ----

    private static CompletableFuture<Suggestions> suggestBlocks(SuggestionsBuilder builder) {
        return SharedSuggestionProvider.suggest(ServerLevelBlockAccess.supportedBlockSuggestions(), builder);
    }

    private static CompletableFuture<Suggestions> suggestTwoArgBlocks(
            CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder
    ) {
        String remaining = builder.getRemaining();
        int space = remaining.lastIndexOf(' ');
        if (space >= 0) {
            SuggestionsBuilder sub = builder.createOffset(builder.getStart() + space + 1);
            return SharedSuggestionProvider.suggest(ServerLevelBlockAccess.supportedBlockSuggestions(), sub);
        }
        return SharedSuggestionProvider.suggest(ServerLevelBlockAccess.supportedBlockSuggestions(), builder);
    }

    private static CompletableFuture<Suggestions> suggestSchematics(
            CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder
    ) {
        MinecraftServer server = ctx.getSource().getServer();
        if (server == null) {
            return builder.buildFuture();
        }
        try {
            List<String> names = SelectionEvents.getSchematicStorage(server).list();
            return SharedSuggestionProvider.suggest(names, builder);
        } catch (IOException ignored) {
            return builder.buildFuture();
        }
    }

    // ---- M1 Handlers ----

    private enum TransformOp {
        EXPAND, CONTRACT, SHIFT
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

    private static int setPosition(CommandContext<CommandSourceStack> context, boolean first, BlockPos explicitPos) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        BlockPos pos = explicitPos != null ? explicitPos : player.blockPosition();
        SelectionEvents.selectCorner(player, pos, first,
                message -> source.sendSuccess(() -> message, false));
        return 1;
    }

    private static int deselect(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        SelectionEvents.deselect(player);
        source.sendSuccess(() -> Component.translatable("command.almaedit.desel.success"), false);
        return 1;
    }

    private static int expandVert(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        Selection selection = SelectionEvents.getSelection(player);
        if (!selection.isComplete()) {
            reportIncompleteSelection(source, selection);
            return 0;
        }
        int minY = player.serverLevel().getMinBuildHeight();
        int maxY = player.serverLevel().getMaxBuildHeight() - 1;
        Selection updated = selection.expandVert(minY, maxY);
        SelectionEvents.setSelection(player, updated);
        source.sendSuccess(() -> Component.translatable("command.almaedit.expand.vert",
                minY, maxY, updated.sizeX(), updated.sizeY(), updated.sizeZ()), false);
        return 1;
    }

    private static int transformSelection(CommandContext<CommandSourceStack> context, TransformOp op,
                                          int amount, String rawDirection) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        Selection selection = SelectionEvents.getSelection(player);
        if (!selection.isComplete()) {
            reportIncompleteSelection(source, selection);
            return 0;
        }
        SelectionDirection dir = resolveDirection(player, rawDirection, source);
        if (dir == null) {
            return 0;
        }
        Selection updated;
        try {
            updated = switch (op) {
                case EXPAND -> selection.expand(dir, amount);
                case CONTRACT -> selection.contract(dir, amount);
                case SHIFT -> selection.shift(dir, amount);
            };
        } catch (ArithmeticException overflow) {
            source.sendFailure(Component.translatable("command.almaedit.selection.coord_overflow"));
            return 0;
        }
        SelectionEvents.setSelection(player, updated);
        String key = switch (op) {
            case EXPAND -> "command.almaedit.expand.success";
            case CONTRACT -> "command.almaedit.contract.success";
            case SHIFT -> "command.almaedit.shift.success";
        };
        source.sendSuccess(() -> Component.translatable(key,
                amount, dir.canonicalName(), updated.sizeX(), updated.sizeY(), updated.sizeZ()), false);
        return 1;
    }

    private static int showSize(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        SelectionShapeType shapeType = SelectionEvents.getShapeType(player);
        if (shapeType != SelectionShapeType.CUBOID) {
            Optional<RegionShape> shapeOpt = activeShape(player);
            if (shapeOpt.isEmpty()) {
                source.sendFailure(Component.translatable("command.almaedit.sel.shape_incomplete", shapeType.id()));
                return 0;
            }
            RegionShape shape = shapeOpt.get();
            SelectionBounds b = shape.boundingBox();
            source.sendSuccess(() -> Component.translatable("command.almaedit.size.shape",
                    shapeType.id(), b.sizeX(), b.sizeY(), b.sizeZ(), shape.estimatedVolume()), false);
            return 1;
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

    private static int countBlocks(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        String rawMask = StringArgumentType.getString(context, "mask").trim();
        Optional<BlockMask<BlockSnapshot>> maskOpt = BlockPatternResolver.resolveMask(rawMask, AlmaEditConfig.allowBlockEntities());
        if (maskOpt.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.pattern.invalid_mask", rawMask));
            return 0;
        }
        Optional<RegionShape> shapeOpt = requireActiveShape(source, player);
        if (shapeOpt.isEmpty()) {
            return 0;
        }
        long maxVol = AlmaEditConfig.maxAsyncVolume();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        EditResult<BlockSnapshot> result = RegionEditor.count(shapeOpt.get(), maskOpt.get(), world, maxVol);
        if (result.status() == EditResult.Status.SUCCESS) {
            source.sendSuccess(() -> Component.translatable("command.almaedit.count.success",
                    result.changedCount(), rawMask, result.selectionVolume()), false);
            return result.changedCount();
        }
        return reportEditFailure(source, SelectionEvents.getSelection(player), result,
                "command.almaedit.set.unsupported_source", maxVol);
    }

    private static int showDistribution(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        Optional<RegionShape> shapeOpt = requireActiveShape(source, player);
        if (shapeOpt.isEmpty()) {
            return 0;
        }
        long maxVol = AlmaEditConfig.maxAsyncVolume();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        RegionEditor.DistributionResult<BlockSnapshot> dist = RegionEditor.distribution(shapeOpt.get(), world, maxVol);
        if (!dist.isSuccess()) {
            return reportEditFailure(source, SelectionEvents.getSelection(player), dist.error(),
                    "command.almaedit.set.unsupported_source", maxVol);
        }
        source.sendSuccess(() -> Component.translatable("command.almaedit.distr.header",
                dist.totalBlocks(), dist.entries().size()), false);
        int shown = Math.min(MAX_DISTR_LINES, dist.entries().size());
        for (int i = 0; i < shown; i++) {
            Map.Entry<BlockSnapshot, Integer> entry = dist.entries().get(i);
            String blockId = BuiltInRegistries.BLOCK.getKey(entry.getKey().state().getBlock()).toString();
            int count = entry.getValue();
            String pct = String.format(Locale.ROOT, "%.1f%%", (count * 100.0) / Math.max(1L, dist.totalBlocks()));
            source.sendSuccess(() -> Component.translatable("command.almaedit.distr.entry",
                    pct, count, blockId), false);
        }
        return dist.entries().size();
    }

    // ---- M4: Set & Replace ----

    private static int fillSelection(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        String rawPattern = StringArgumentType.getString(context, "pattern").trim();
        Optional<BlockPattern<BlockSnapshot>> patternOpt =
                BlockPatternResolver.resolvePattern(rawPattern, AlmaEditConfig.allowBlockEntities());
        if (patternOpt.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.set.unsupported_block", rawPattern));
            return 0;
        }
        Optional<RegionShape> shapeOpt = requireActiveShape(source, player);
        if (shapeOpt.isEmpty()) {
            return 0;
        }
        long maxVol = AlmaEditConfig.maxAsyncVolume();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        RegionEditor.PlanResult<BlockSnapshot> plan = RegionEditor.planShapeEdit(
                shapeOpt.get(), null, patternOpt.get(), world, new Random(), maxVol);
        EditResult<BlockSnapshot> result = SelectionEvents.dispatchPlan(player, "//set " + rawPattern, plan, world);

        return switch (result.status()) {
            case SUCCESS -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.set.success",
                        result.changedCount(), rawPattern, result.selectionVolume()), false);
                yield result.changedCount();
            }
            case QUEUED -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.async.started",
                        result.changedCount()), false);
                yield 1;
            }
            case NO_OP -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.set.no_op",
                        result.selectionVolume(), rawPattern), false);
                yield 1;
            }
            default -> reportEditFailure(source, SelectionEvents.getSelection(player), result,
                    "command.almaedit.set.unsupported_source", maxVol);
        };
    }

    private static int replaceSelection(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        String rawArgs = StringArgumentType.getString(context, "args").trim();
        String[] tokens = rawArgs.split("\\s+", 2);
        if (tokens.length < 2 || tokens[0].isEmpty() || tokens[1].isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.replace.usage"));
            return 0;
        }
        String fromRaw = tokens[0];
        String toRaw = tokens[1];
        boolean allowEntities = AlmaEditConfig.allowBlockEntities();

        Optional<BlockMask<BlockSnapshot>> maskOpt = BlockPatternResolver.resolveMask(fromRaw, allowEntities);
        if (maskOpt.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.replace.unsupported_source_block", fromRaw));
            return 0;
        }
        Optional<BlockPattern<BlockSnapshot>> patternOpt = BlockPatternResolver.resolvePattern(toRaw, allowEntities);
        if (patternOpt.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.replace.unsupported_target_block", toRaw));
            return 0;
        }
        Optional<RegionShape> shapeOpt = requireActiveShape(source, player);
        if (shapeOpt.isEmpty()) {
            return 0;
        }
        long maxVol = AlmaEditConfig.maxAsyncVolume();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        RegionEditor.PlanResult<BlockSnapshot> plan = RegionEditor.planShapeEdit(
                shapeOpt.get(), maskOpt.get(), patternOpt.get(), world, new Random(), maxVol);
        EditResult<BlockSnapshot> result = SelectionEvents.dispatchPlan(
                player, "//replace " + fromRaw + " " + toRaw, plan, world);

        return switch (result.status()) {
            case SUCCESS -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.replace.success",
                        result.changedCount(), fromRaw, toRaw, result.selectionVolume()), false);
                yield result.changedCount();
            }
            case QUEUED -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.async.started",
                        result.changedCount()), false);
                yield 1;
            }
            case NO_MATCH -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.replace.no_match",
                        fromRaw, result.selectionVolume()), false);
                yield 1;
            }
            case NO_OP -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.replace.no_op",
                        toRaw, result.selectionVolume()), false);
                yield 1;
            }
            default -> reportEditFailure(source, SelectionEvents.getSelection(player), result,
                    "command.almaedit.replace.unsupported_source", maxVol);
        };
    }

    // ---- M2: Copy, Cut, Paste, Rotate, Flip ----

    private static int copySelection(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        Optional<RegionShape> shapeOpt = requireActiveShape(source, player);
        if (shapeOpt.isEmpty()) {
            return 0;
        }
        BlockPos feet = player.blockPosition();
        Selection.Point origin = new Selection.Point(feet.getX(), feet.getY(), feet.getZ());
        EditClipboard<BlockSnapshot> clipboard = SelectionEvents.getEditClipboard(server);
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        long maxVol = AlmaEditConfig.maxAsyncVolume();

        EditResult<BlockSnapshot> result = RegionEditor.copyShape(shapeOpt.get(), origin, world, clipboard, player.getUUID(), maxVol);
        if (result.status() == EditResult.Status.SUCCESS) {
            SelectionEvents.syncClipboardToPlayer(player);
            source.sendSuccess(() -> Component.translatable("command.almaedit.copy.success",
                    result.changedCount()), false);
            return result.changedCount();
        }
        return reportEditFailure(source, SelectionEvents.getSelection(player), result,
                "command.almaedit.copy.unsupported_source", maxVol);
    }

    private static int cutSelection(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        Optional<RegionShape> shapeOpt = requireActiveShape(source, player);
        if (shapeOpt.isEmpty()) {
            return 0;
        }
        BlockPos feet = player.blockPosition();
        Selection.Point origin = new Selection.Point(feet.getX(), feet.getY(), feet.getZ());
        EditClipboard<BlockSnapshot> clipboard = SelectionEvents.getEditClipboard(server);
        EditHistory<BlockSnapshot> history = SelectionEvents.getEditHistory(server);
        String dim = player.serverLevel().dimension().location().toString();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        long maxVol = AlmaEditConfig.maxEditVolume();

        EditResult<BlockSnapshot> result = RegionEditor.cutShape(
                shapeOpt.get(), origin, BlockSnapshot.of(Blocks.AIR.defaultBlockState()),
                world, clipboard, history, player.getUUID(), dim, maxVol);
        return switch (result.status()) {
            case SUCCESS -> {
                AlmaEditAudit.logEdit(player, "//cut", "volume=" + result.selectionVolume(), result.changedCount());
                SelectionEvents.syncAllToPlayer(player);
                source.sendSuccess(() -> Component.translatable("command.almaedit.cut.success",
                        result.changedCount(), result.selectionVolume()), false);
                yield result.changedCount();
            }
            case NO_OP -> {
                SelectionEvents.syncClipboardToPlayer(player);
                source.sendSuccess(() -> Component.translatable("command.almaedit.cut.no_op",
                        result.selectionVolume()), false);
                yield 1;
            }
            default -> reportEditFailure(source, SelectionEvents.getSelection(player), result,
                    "command.almaedit.copy.unsupported_source", maxVol);
        };
    }

    private static int pasteSelection(CommandContext<CommandSourceStack> context, String rawFlags) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        PasteOptions options = parsePasteOptions(rawFlags);
        if (options == null) {
            source.sendFailure(Component.translatable("command.almaedit.paste.invalid_flags", rawFlags));
            return 0;
        }
        BlockPos feet = player.blockPosition();
        Selection.Point pasteOrigin = new Selection.Point(feet.getX(), feet.getY(), feet.getZ());
        EditClipboard<BlockSnapshot> clipboard = SelectionEvents.getEditClipboard(server);
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        long maxVol = AlmaEditConfig.maxAsyncVolume();

        RegionEditor.PlanResult<BlockSnapshot> plan = RegionEditor.planPaste(
                pasteOrigin, options, BlockSnapshot::isAir, world, clipboard, player.getUUID(), maxVol);
        EditResult<BlockSnapshot> result = SelectionEvents.dispatchPlan(player, "//paste", plan, world);

        return switch (result.status()) {
            case SUCCESS -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.paste.success",
                        result.changedCount(), result.selectionVolume()), false);
                yield result.changedCount();
            }
            case QUEUED -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.async.started",
                        result.changedCount()), false);
                yield 1;
            }
            case NO_CLIPBOARD -> {
                source.sendFailure(Component.translatable("command.almaedit.paste.no_clipboard"));
                yield 0;
            }
            case NO_COPY_ORIGIN -> {
                source.sendFailure(Component.translatable("command.almaedit.paste.no_origin"));
                yield 0;
            }
            case NO_OP -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.paste.no_op",
                        result.selectionVolume()), false);
                yield 1;
            }
            default -> reportEditFailure(source, SelectionEvents.getSelection(player), result,
                    "command.almaedit.paste.unsupported_target", maxVol);
        };
    }

    private static PasteOptions parsePasteOptions(String rawFlags) {
        if (rawFlags == null || rawFlags.isBlank()) {
            return PasteOptions.DEFAULT;
        }
        boolean ignoreAir = false;
        boolean atOrigin = false;
        for (String tok : rawFlags.trim().split("\\s+")) {
            if (!tok.startsWith("-") || tok.length() < 2) {
                return null;
            }
            for (int i = 1; i < tok.length(); i++) {
                char c = tok.charAt(i);
                if (c == 'a') {
                    ignoreAir = true;
                } else if (c == 'o') {
                    atOrigin = true;
                } else {
                    return null;
                }
            }
        }
        return new PasteOptions(ignoreAir, atOrigin);
    }

    private static int rotateClipboard(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        int degrees = IntegerArgumentType.getInteger(context, "degrees");
        if (degrees % 90 != 0) {
            source.sendFailure(Component.translatable("command.almaedit.rotate.invalid_degrees", degrees));
            return 0;
        }
        EditClipboard<BlockSnapshot> clipboard = SelectionEvents.getEditClipboard(server);
        Optional<ClipboardEntry<BlockSnapshot>> entryOpt = clipboard.get(player.getUUID());
        if (entryOpt.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.paste.no_clipboard"));
            return 0;
        }
        ClipboardEntry<BlockSnapshot> rotated = entryOpt.get().rotated(
                degrees, snapshot -> snapshot.rotate(Rotation.CLOCKWISE_90));
        clipboard.set(player.getUUID(), rotated);
        SelectionEvents.syncClipboardToPlayer(player);
        source.sendSuccess(() -> Component.translatable("command.almaedit.rotate.success",
                degrees, rotated.sizeX(), rotated.sizeY(), rotated.sizeZ()), false);
        return 1;
    }

    private static int flipClipboard(CommandContext<CommandSourceStack> context, String rawDirection) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        EditClipboard<BlockSnapshot> clipboard = SelectionEvents.getEditClipboard(server);
        Optional<ClipboardEntry<BlockSnapshot>> entryOpt = clipboard.get(player.getUUID());
        if (entryOpt.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.paste.no_clipboard"));
            return 0;
        }
        SelectionDirection dir = resolveDirection(player, rawDirection, source);
        if (dir == null) {
            return 0;
        }
        UnaryOperator<BlockSnapshot> stateMirror = switch (dir.axis()) {
            case X -> snapshot -> snapshot.mirror(Mirror.FRONT_BACK);
            case Z -> snapshot -> snapshot.mirror(Mirror.LEFT_RIGHT);
            case Y -> BlockSnapshot::flipVertical;
        };
        ClipboardEntry<BlockSnapshot> flipped = entryOpt.get().flipped(dir.axis(), stateMirror);
        clipboard.set(player.getUUID(), flipped);
        SelectionEvents.syncClipboardToPlayer(player);
        source.sendSuccess(() -> Component.translatable("command.almaedit.flip.success",
                dir.canonicalName()), false);
        return 1;
    }

    // ---- M3: Schematics ----

    private static int saveSchematic(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        String name = StringArgumentType.getString(context, "name");
        if (!SchematicNameValidator.isValid(name)) {
            source.sendFailure(Component.translatable("command.almaedit.schem.invalid_name", name));
            return 0;
        }
        Optional<ClipboardEntry<BlockSnapshot>> entryOpt = SelectionEvents.getEditClipboard(server).get(player.getUUID());
        if (entryOpt.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.paste.no_clipboard"));
            return 0;
        }
        SchematicStorage storage = SelectionEvents.getSchematicStorage(server);
        try {
            storage.save(name, entryOpt.get());
            source.sendSuccess(() -> Component.translatable("command.almaedit.schem.saved",
                    name, entryOpt.get().blocks().size()), false);
            return 1;
        } catch (IOException e) {
            source.sendFailure(Component.translatable("command.almaedit.schem.io_error", e.getMessage()));
            return 0;
        }
    }

    private static int loadSchematic(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        String name = StringArgumentType.getString(context, "name");
        if (!SchematicNameValidator.isValid(name)) {
            source.sendFailure(Component.translatable("command.almaedit.schem.invalid_name", name));
            return 0;
        }
        SchematicStorage storage = SelectionEvents.getSchematicStorage(server);
        try {
            SchematicCodec.DecodeResult decoded = storage.load(
                    name, AlmaEditConfig.maxAsyncVolume(), AlmaEditConfig.allowBlockEntities());
            if (!decoded.isSuccess()) {
                source.sendFailure(Component.translatable(decoded.errorKey(), decoded.errorArgs()));
                return 0;
            }
            ClipboardEntry<BlockSnapshot> entry = decoded.entry();
            SelectionEvents.getEditClipboard(server).set(player.getUUID(), entry);
            SelectionEvents.syncClipboardToPlayer(player);
            source.sendSuccess(() -> Component.translatable("command.almaedit.schem.loaded",
                    name, entry.sizeX(), entry.sizeY(), entry.sizeZ(), entry.blocks().size()), false);
            return 1;
        } catch (IOException e) {
            source.sendFailure(Component.translatable("command.almaedit.schem.io_error", e.getMessage()));
            return 0;
        }
    }

    private static int listSchematics(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        try {
            List<String> names = SelectionEvents.getSchematicStorage(server).list();
            if (names.isEmpty()) {
                source.sendSuccess(() -> Component.translatable("command.almaedit.schem.list_empty"), false);
                return 0;
            }
            source.sendSuccess(() -> Component.translatable("command.almaedit.schem.list",
                    names.size(), String.join(", ", names)), false);
            return names.size();
        } catch (IOException e) {
            source.sendFailure(Component.translatable("command.almaedit.schem.io_error", e.getMessage()));
            return 0;
        }
    }

    private static int deleteSchematic(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        String name = StringArgumentType.getString(context, "name");
        if (!SchematicNameValidator.isValid(name)) {
            source.sendFailure(Component.translatable("command.almaedit.schem.invalid_name", name));
            return 0;
        }
        try {
            if (!SelectionEvents.getSchematicStorage(server).delete(name)) {
                source.sendFailure(Component.translatable("command.almaedit.schem.not_found", name));
                return 0;
            }
            source.sendSuccess(() -> Component.translatable("command.almaedit.schem.deleted", name), false);
            return 1;
        } catch (IOException e) {
            source.sendFailure(Component.translatable("command.almaedit.schem.io_error", e.getMessage()));
            return 0;
        }
    }

    // ---- M5: Region Builders, Geometry, Terrain, Brushes, Selection Shapes ----

    private static int fillBoundaryShape(CommandContext<CommandSourceStack> context, boolean wallsOnly) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        Selection selection = SelectionEvents.getSelection(player);
        if (!selection.isComplete()) {
            reportIncompleteSelection(source, selection);
            return 0;
        }
        String rawPattern = StringArgumentType.getString(context, "pattern").trim();
        Optional<BlockPattern<BlockSnapshot>> patternOpt =
                BlockPatternResolver.resolvePattern(rawPattern, AlmaEditConfig.allowBlockEntities());
        if (patternOpt.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.set.unsupported_block", rawPattern));
            return 0;
        }
        RegionShape shape = wallsOnly ? RegionShapes.walls(selection) : RegionShapes.outline(selection);
        long maxVol = AlmaEditConfig.maxAsyncVolume();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        RegionEditor.PlanResult<BlockSnapshot> plan =
                RegionEditor.planShapeEdit(shape, null, patternOpt.get(), world, new Random(), maxVol);
        String op = wallsOnly ? "//walls" : "//outline";
        EditResult<BlockSnapshot> result = SelectionEvents.dispatchPlan(player, op, plan, world);
        return reportGenericShapeEdit(source, selection, result, rawPattern, maxVol);
    }

    private static int stackSelection(CommandContext<CommandSourceStack> context, int count, String rawDirection) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        Selection selection = SelectionEvents.getSelection(player);
        if (!selection.isComplete()) {
            reportIncompleteSelection(source, selection);
            return 0;
        }
        SelectionDirection dir = resolveDirection(player, rawDirection, source);
        if (dir == null) {
            return 0;
        }
        long maxVol = AlmaEditConfig.maxAsyncVolume();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        RegionEditor.PlanResult<BlockSnapshot> plan = RegionEditor.planStack(selection, dir, count, world, maxVol);
        EditResult<BlockSnapshot> result = SelectionEvents.dispatchPlan(player, "//stack " + count, plan, world);
        return switch (result.status()) {
            case SUCCESS -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.stack.success",
                        count, dir.canonicalName(), result.changedCount()), false);
                yield result.changedCount();
            }
            case QUEUED -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.async.started",
                        result.changedCount()), false);
                yield 1;
            }
            case NO_OP -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.edit.no_op"), false);
                yield 1;
            }
            default -> reportEditFailure(source, selection, result, "command.almaedit.set.unsupported_source", maxVol);
        };
    }

    private static int moveSelection(CommandContext<CommandSourceStack> context, int distance, String rawDirection) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        Selection selection = SelectionEvents.getSelection(player);
        if (!selection.isComplete()) {
            reportIncompleteSelection(source, selection);
            return 0;
        }
        SelectionDirection dir = resolveDirection(player, rawDirection, source);
        if (dir == null) {
            return 0;
        }
        long maxVol = AlmaEditConfig.maxAsyncVolume();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        RegionEditor.PlanResult<BlockSnapshot> plan = RegionEditor.planMove(
                selection, dir, distance, BlockSnapshot.of(Blocks.AIR.defaultBlockState()), world, maxVol);
        EditResult<BlockSnapshot> result = SelectionEvents.dispatchPlan(player, "//move " + distance, plan, world);
        return switch (result.status()) {
            case SUCCESS -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.move.success",
                        distance, dir.canonicalName(), result.changedCount()), false);
                yield result.changedCount();
            }
            case QUEUED -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.async.started",
                        result.changedCount()), false);
                yield 1;
            }
            case NO_OP -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.edit.no_op"), false);
                yield 1;
            }
            default -> reportEditFailure(source, selection, result, "command.almaedit.set.unsupported_source", maxVol);
        };
    }

    private static int generateSphere(CommandContext<CommandSourceStack> context, boolean hollow) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        String[] tokens = StringArgumentType.getString(context, "args").trim().split("\\s+");
        if (tokens.length != 2) {
            source.sendFailure(Component.translatable("command.almaedit.geo.sphere_usage"));
            return 0;
        }
        Optional<BlockPattern<BlockSnapshot>> patternOpt =
                BlockPatternResolver.resolvePattern(tokens[0], AlmaEditConfig.allowBlockEntities());
        if (patternOpt.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.set.unsupported_block", tokens[0]));
            return 0;
        }
        int radius;
        try {
            radius = Integer.parseInt(tokens[1]);
        } catch (NumberFormatException e) {
            source.sendFailure(Component.translatable("command.almaedit.geo.invalid_number", tokens[1]));
            return 0;
        }
        if (radius < 0 || radius > 128) {
            source.sendFailure(Component.translatable("command.almaedit.geo.invalid_radius", radius));
            return 0;
        }
        BlockPos feet = player.blockPosition();
        RegionShape shape = new SphereShape(new Selection.Point(feet.getX(), feet.getY(), feet.getZ()), radius, hollow);
        long maxVol = AlmaEditConfig.maxAsyncVolume();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        RegionEditor.PlanResult<BlockSnapshot> plan =
                RegionEditor.planShapeEdit(shape, null, patternOpt.get(), world, new Random(), maxVol);
        EditResult<BlockSnapshot> result = SelectionEvents.dispatchPlan(
                player, hollow ? "//hsphere" : "//sphere", plan, world);
        return reportGenericShapeEdit(source, SelectionEvents.getSelection(player), result, tokens[0], maxVol);
    }

    private static int generateCylinder(CommandContext<CommandSourceStack> context, boolean hollow) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        String[] tokens = StringArgumentType.getString(context, "args").trim().split("\\s+");
        if (tokens.length < 2 || tokens.length > 3) {
            source.sendFailure(Component.translatable("command.almaedit.geo.cyl_usage"));
            return 0;
        }
        Optional<BlockPattern<BlockSnapshot>> patternOpt =
                BlockPatternResolver.resolvePattern(tokens[0], AlmaEditConfig.allowBlockEntities());
        if (patternOpt.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.set.unsupported_block", tokens[0]));
            return 0;
        }
        int radius;
        int height = 1;
        try {
            radius = Integer.parseInt(tokens[1]);
            if (tokens.length == 3) {
                height = Integer.parseInt(tokens[2]);
            }
        } catch (NumberFormatException e) {
            source.sendFailure(Component.translatable("command.almaedit.geo.cyl_usage"));
            return 0;
        }
        if (radius < 0 || radius > 128 || height <= 0 || height > 256) {
            source.sendFailure(Component.translatable("command.almaedit.geo.invalid_radius", radius));
            return 0;
        }
        BlockPos feet = player.blockPosition();
        RegionShape shape = new CylinderShape(new Selection.Point(feet.getX(), feet.getY(), feet.getZ()), radius, height, hollow);
        long maxVol = AlmaEditConfig.maxAsyncVolume();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        RegionEditor.PlanResult<BlockSnapshot> plan =
                RegionEditor.planShapeEdit(shape, null, patternOpt.get(), world, new Random(), maxVol);
        EditResult<BlockSnapshot> result = SelectionEvents.dispatchPlan(
                player, hollow ? "//hcyl" : "//cyl", plan, world);
        return reportGenericShapeEdit(source, SelectionEvents.getSelection(player), result, tokens[0], maxVol);
    }

    private static int generatePyramid(CommandContext<CommandSourceStack> context, boolean hollow) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        String[] tokens = StringArgumentType.getString(context, "args").trim().split("\\s+");
        if (tokens.length != 2) {
            source.sendFailure(Component.translatable("command.almaedit.geo.pyramid_usage"));
            return 0;
        }
        Optional<BlockPattern<BlockSnapshot>> patternOpt =
                BlockPatternResolver.resolvePattern(tokens[0], AlmaEditConfig.allowBlockEntities());
        if (patternOpt.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.set.unsupported_block", tokens[0]));
            return 0;
        }
        int height;
        try {
            height = Integer.parseInt(tokens[1]);
        } catch (NumberFormatException e) {
            source.sendFailure(Component.translatable("command.almaedit.geo.invalid_number", tokens[1]));
            return 0;
        }
        if (height <= 0 || height > 128) {
            source.sendFailure(Component.translatable("command.almaedit.geo.invalid_radius", height));
            return 0;
        }
        BlockPos feet = player.blockPosition();
        RegionShape shape = new PyramidShape(new Selection.Point(feet.getX(), feet.getY(), feet.getZ()), height, hollow);
        long maxVol = AlmaEditConfig.maxAsyncVolume();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        RegionEditor.PlanResult<BlockSnapshot> plan =
                RegionEditor.planShapeEdit(shape, null, patternOpt.get(), world, new Random(), maxVol);
        EditResult<BlockSnapshot> result = SelectionEvents.dispatchPlan(
                player, hollow ? "//hpyramid" : "//pyramid", plan, world);
        return reportGenericShapeEdit(source, SelectionEvents.getSelection(player), result, tokens[0], maxVol);
    }

    private static int generateLine(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        Selection selection = SelectionEvents.getSelection(player);
        if (!selection.isComplete()) {
            reportIncompleteSelection(source, selection);
            return 0;
        }
        String rawPattern = StringArgumentType.getString(context, "pattern").trim();
        Optional<BlockPattern<BlockSnapshot>> patternOpt =
                BlockPatternResolver.resolvePattern(rawPattern, AlmaEditConfig.allowBlockEntities());
        if (patternOpt.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.set.unsupported_block", rawPattern));
            return 0;
        }
        List<Selection.Point> linePoints = BresenhamLine.trace(selection.first(), selection.second());
        RegionShape shape = RegionShapes.pointList(linePoints);
        long maxVol = AlmaEditConfig.maxAsyncVolume();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        RegionEditor.PlanResult<BlockSnapshot> plan =
                RegionEditor.planShapeEdit(shape, null, patternOpt.get(), world, new Random(), maxVol);
        EditResult<BlockSnapshot> result = SelectionEvents.dispatchPlan(player, "//line", plan, world);
        return reportGenericShapeEdit(source, selection, result, rawPattern, maxVol);
    }

    private static int overlaySelection(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        Selection selection = SelectionEvents.getSelection(player);
        if (!selection.isComplete()) {
            reportIncompleteSelection(source, selection);
            return 0;
        }
        String rawPattern = StringArgumentType.getString(context, "pattern").trim();
        Optional<BlockPattern<BlockSnapshot>> patternOpt =
                BlockPatternResolver.resolvePattern(rawPattern, AlmaEditConfig.allowBlockEntities());
        if (patternOpt.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.set.unsupported_block", rawPattern));
            return 0;
        }
        long maxVol = AlmaEditConfig.maxAsyncVolume();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        RegionEditor.PlanResult<BlockSnapshot> plan = RegionEditor.planOverlay(
                selection, patternOpt.get(), BlockSnapshot::isAir, world, new Random(), maxVol);
        EditResult<BlockSnapshot> result = SelectionEvents.dispatchPlan(player, "//overlay", plan, world);
        return reportGenericShapeEdit(source, selection, result, rawPattern, maxVol);
    }

    private static int smoothSelection(CommandContext<CommandSourceStack> context, int iterations) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        Selection selection = SelectionEvents.getSelection(player);
        if (!selection.isComplete()) {
            reportIncompleteSelection(source, selection);
            return 0;
        }
        long maxVol = AlmaEditConfig.maxAsyncVolume();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        RegionEditor.PlanResult<BlockSnapshot> plan = RegionEditor.planSmooth(
                selection.bounds(), iterations, BlockSnapshot::isAir,
                BlockSnapshot.of(Blocks.AIR.defaultBlockState()), world, maxVol);
        EditResult<BlockSnapshot> result = SelectionEvents.dispatchPlan(player, "//smooth", plan, world);
        return switch (result.status()) {
            case SUCCESS -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.smooth.success",
                        result.changedCount(), iterations), false);
                yield result.changedCount();
            }
            case QUEUED -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.async.started",
                        result.changedCount()), false);
                yield 1;
            }
            case NO_OP -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.edit.no_op"), false);
                yield 1;
            }
            default -> reportEditFailure(source, selection, result, "command.almaedit.set.unsupported_source", maxVol);
        };
    }

    private static int bindBrush(CommandContext<CommandSourceStack> context, BrushSession.BrushType type) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        String itemId = SelectionEvents.currentMainHandItemId(player);
        if (itemId == null || SelectionWand.isWand(player.getMainHandItem())) {
            source.sendFailure(Component.translatable("command.almaedit.brush.invalid_item"));
            return 0;
        }
        String[] tokens = StringArgumentType.getString(context, "args").trim().split("\\s+");
        if (tokens.length < 2 || tokens.length > 3) {
            source.sendFailure(Component.translatable("command.almaedit.brush.usage"));
            return 0;
        }
        Optional<BlockPattern<BlockSnapshot>> patternOpt =
                BlockPatternResolver.resolvePattern(tokens[0], AlmaEditConfig.allowBlockEntities());
        if (patternOpt.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.set.unsupported_block", tokens[0]));
            return 0;
        }
        int radius;
        int height = 1;
        try {
            radius = Integer.parseInt(tokens[1]);
            if (tokens.length == 3) {
                height = Integer.parseInt(tokens[2]);
            }
        } catch (NumberFormatException e) {
            source.sendFailure(Component.translatable("command.almaedit.brush.usage"));
            return 0;
        }
        if (radius < 0 || radius > 16 || height <= 0 || height > 32) {
            source.sendFailure(Component.translatable("command.almaedit.brush.invalid_radius"));
            return 0;
        }
        SelectionEvents.getBrushSession(server).bind(player.getUUID(), itemId,
                new BrushSession.BrushBinding(type, patternOpt.get(), tokens[0], radius, height));
        source.sendSuccess(() -> Component.translatable("command.almaedit.brush.bound",
                type.name().toLowerCase(Locale.ROOT), itemId, tokens[0], radius), false);
        return 1;
    }

    private static int bindSmoothBrush(CommandContext<CommandSourceStack> context, int radius, int iterations) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        String itemId = SelectionEvents.currentMainHandItemId(player);
        if (itemId == null || SelectionWand.isWand(player.getMainHandItem())) {
            source.sendFailure(Component.translatable("command.almaedit.brush.invalid_item"));
            return 0;
        }
        SelectionEvents.getBrushSession(server).bind(player.getUUID(), itemId,
                new BrushSession.BrushBinding(BrushSession.BrushType.SMOOTH, null, "smooth", radius, iterations));
        source.sendSuccess(() -> Component.translatable("command.almaedit.brush.bound_smooth",
                itemId, radius, iterations), false);
        return 1;
    }

    private static int unbindBrush(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        String itemId = SelectionEvents.currentMainHandItemId(player);
        if (itemId == null) {
            source.sendFailure(Component.translatable("command.almaedit.brush.invalid_item"));
            return 0;
        }
        boolean removed = SelectionEvents.getBrushSession(server).unbind(player.getUUID(), itemId);
        if (!removed) {
            source.sendFailure(Component.translatable("command.almaedit.brush.not_bound", itemId));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("command.almaedit.brush.unbound", itemId), false);
        return 1;
    }

    private static int setSelectionShape(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        String raw = StringArgumentType.getString(context, "shape");
        Optional<SelectionShapeType> parsed = SelectionShapeType.parse(raw);
        if (parsed.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.sel.invalid_shape", raw));
            return 0;
        }
        SelectionEvents.setShapeType(player, parsed.get());
        source.sendSuccess(() -> Component.translatable("command.almaedit.sel.changed", parsed.get().id()), false);
        return 1;
    }

    // ---- Undo, Redo, Cancel, Selvis ----

    private static int undoEdit(CommandContext<CommandSourceStack> context) {
        return replayHistoryEdit(context.getSource(), true);
    }

    private static int redoEdit(CommandContext<CommandSourceStack> context) {
        return replayHistoryEdit(context.getSource(), false);
    }

    static void executeUndoFromKey(ServerPlayer player) {
        replayHistoryEdit(player.createCommandSourceStack(), true);
    }

    static void executeRedoFromKey(ServerPlayer player) {
        replayHistoryEdit(player.createCommandSourceStack(), false);
    }

    private static int replayHistoryEdit(CommandSourceStack source, boolean undoDirection) {
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        EditHistory<BlockSnapshot> history = SelectionEvents.getEditHistory(server);
        String dimensionId = player.serverLevel().dimension().location().toString();
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());

        EditResult<BlockSnapshot> result = undoDirection
                ? RegionEditor.undo(world, history, player.getUUID(), dimensionId)
                : RegionEditor.redo(world, history, player.getUUID(), dimensionId);
        String prefix = undoDirection ? "command.almaedit.undo." : "command.almaedit.redo.";
        return switch (result.status()) {
            case SUCCESS -> {
                AlmaEditAudit.logEdit(player, undoDirection ? "//undo" : "//redo", "history", result.changedCount());
                SelectionEvents.syncSelectionToPlayer(player);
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
            default -> 0;
        };
    }

    private static int cancelAsyncJob(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        Optional<EditJob.Completion<BlockSnapshot>> cancelled =
                SelectionEvents.getEditQueue(server).cancel(player.getUUID());
        if (cancelled.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.cancel.none"));
            return 0;
        }
        EditJob.Completion<BlockSnapshot> comp = cancelled.get();
        if (comp.result().rollbackFailures() > 0) {
            source.sendFailure(Component.translatable("command.almaedit.cancel.partial",
                    comp.label(), comp.result().rollbackFailures()));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("command.almaedit.cancel.success",
                comp.label(), comp.result().changedCount()), false);
        return 1;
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

    private static int toggleDepthTest(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        boolean depth = SelectionEvents.toggleDepthTest(player);
        sendDepthFeedback(source, depth);
        return 1;
    }

    private static int setDepthTest(CommandContext<CommandSourceStack> context, boolean depth) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        SelectionEvents.setDepthTest(player, depth);
        sendDepthFeedback(source, depth);
        return 1;
    }

    private static void sendVisibilityFeedback(CommandSourceStack source, boolean visible) {
        String key = visible ? "command.almaedit.selvis.shown" : "command.almaedit.selvis.hidden";
        source.sendSuccess(() -> Component.translatable(key), false);
    }

    private static void sendDepthFeedback(CommandSourceStack source, boolean depth) {
        String key = depth ? "command.almaedit.selvis.depth_on" : "command.almaedit.selvis.depth_off";
        source.sendSuccess(() -> Component.translatable(key), false);
    }

    // ---- Shared Helpers ----

    private static Optional<RegionShape> activeShape(ServerPlayer player) {
        return RegionShapes.fromSelection(
                SelectionEvents.getShapeType(player),
                SelectionEvents.getSelection(player),
                SelectionEvents.getPolyPoints(player)
        );
    }

    private static Optional<RegionShape> requireActiveShape(CommandSourceStack source, ServerPlayer player) {
        SelectionShapeType type = SelectionEvents.getShapeType(player);
        Optional<RegionShape> shapeOpt = activeShape(player);
        if (shapeOpt.isEmpty()) {
            if (type == SelectionShapeType.CUBOID) {
                reportIncompleteSelection(source, SelectionEvents.getSelection(player));
            } else {
                source.sendFailure(Component.translatable("command.almaedit.sel.shape_incomplete", type.id()));
            }
        }
        return shapeOpt;
    }

    private static SelectionDirection resolveDirection(ServerPlayer player, String raw, CommandSourceStack source) {
        if (raw == null || raw.isBlank()) {
            return SelectionDirection.fromLook(player.getYRot(), player.getXRot());
        }
        Optional<SelectionDirection> parsed = SelectionDirection.parse(raw);
        if (parsed.isEmpty()) {
            source.sendFailure(Component.translatable("command.almaedit.direction.invalid", raw));
            return null;
        }
        return parsed.get();
    }

    private static int reportGenericShapeEdit(CommandSourceStack source, Selection selection,
                                              EditResult<BlockSnapshot> result, String patternLabel, long maxVol) {
        return switch (result.status()) {
            case SUCCESS -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.set.success",
                        result.changedCount(), patternLabel, result.selectionVolume()), false);
                yield result.changedCount();
            }
            case QUEUED -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.async.started",
                        result.changedCount()), false);
                yield 1;
            }
            case NO_OP -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.set.no_op",
                        result.selectionVolume(), patternLabel), false);
                yield 1;
            }
            default -> reportEditFailure(source, selection, result, "command.almaedit.set.unsupported_source", maxVol);
        };
    }

    private static int reportEditFailure(CommandSourceStack source, Selection selection,
                                         EditResult<BlockSnapshot> result, String unsupportedKey, long maxVol) {
        return switch (result.status()) {
            case INCOMPLETE_SELECTION -> {
                reportIncompleteSelection(source, selection);
                yield 0;
            }
            case VOLUME_EXCEEDED -> {
                if (result.volumeOverflow()) {
                    source.sendFailure(Component.translatable("command.almaedit.set.volume_overflow", maxVol));
                } else {
                    source.sendFailure(Component.translatable("command.almaedit.set.volume_exceeded",
                            result.selectionVolume(), maxVol));
                }
                yield 0;
            }
            case JOB_IN_PROGRESS -> {
                source.sendFailure(Component.translatable("command.almaedit.async.busy"));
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
