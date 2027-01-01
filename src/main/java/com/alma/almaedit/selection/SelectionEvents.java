package com.alma.almaedit.selection;

import com.alma.almaedit.async.EditJob;
import com.alma.almaedit.async.TickedEditQueue;
import com.alma.almaedit.config.AlmaEditConfig;
import com.alma.almaedit.edit.BlockSnapshot;
import com.alma.almaedit.edit.ClipboardEntry;
import com.alma.almaedit.edit.EditClipboard;
import com.alma.almaedit.edit.EditHistory;
import com.alma.almaedit.edit.EditResult;
import com.alma.almaedit.edit.RegionEditor;
import com.alma.almaedit.edit.ServerLevelBlockAccess;
import com.alma.almaedit.geometry.BrushSession;
import com.alma.almaedit.geometry.CylinderShape;
import com.alma.almaedit.geometry.RegionShape;
import com.alma.almaedit.geometry.SelectionShapeType;
import com.alma.almaedit.geometry.SphereShape;
import com.alma.almaedit.network.AlmaEditNetwork;
import com.alma.almaedit.network.KeyActionPayload;
import com.alma.almaedit.network.SyncClipboardPreviewPayload;
import com.alma.almaedit.network.SyncOverlayStatePayload;
import com.alma.almaedit.network.SyncSelectionPayload;
import com.alma.almaedit.schematic.SchematicStorage;
import com.alma.almaedit.server.AlmaEditAudit;
import com.alma.almaedit.server.AlmaEditPermissions;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class SelectionEvents {
    private static final double BLOCK_INTERACTION_TOLERANCE = 1.0;
    private static final double BRUSH_REACH_DISTANCE = 64.0;

    private static final Map<MinecraftServer, SelectionSession> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<MinecraftServer, EditHistory<BlockSnapshot>> EDIT_HISTORIES = new ConcurrentHashMap<>();
    private static final Map<MinecraftServer, EditClipboard<BlockSnapshot>> CLIPBOARDS = new ConcurrentHashMap<>();
    private static final Map<MinecraftServer, BrushSession> BRUSHES = new ConcurrentHashMap<>();
    private static final Map<MinecraftServer, TickedEditQueue<BlockSnapshot>> EDIT_QUEUES = new ConcurrentHashMap<>();
    private static final Map<MinecraftServer, Map<UUID, Boolean>> VISIBILITY = new ConcurrentHashMap<>();
    private static final Map<MinecraftServer, Map<UUID, Boolean>> DEPTH_TEST = new ConcurrentHashMap<>();

    private SelectionEvents() {
    }

    public static void register(IEventBus bus) {
        bus.addListener(SelectionEvents::onRegisterCommands);
        bus.addListener(SelectionEvents::onLeftClickBlock);
        bus.addListener(SelectionEvents::onRightClickBlock);
        bus.addListener(SelectionEvents::onRightClickItem);
        bus.addListener(SelectionEvents::onPlayerLoggedIn);
        bus.addListener(SelectionEvents::onPlayerChangedDimension);
        bus.addListener(SelectionEvents::onPlayerLoggedOut);
        bus.addListener(SelectionEvents::onServerTick);
        bus.addListener(SelectionEvents::onServerStopping);
        bus.addListener(SelectionEvents::onServerStopped);
    }

    public static boolean hasSelectionPermission(ServerPlayer player) {
        return AlmaEditPermissions.canUse(player);
    }

    static Component noPermissionMessage() {
        return Component.translatable("message.almaedit.no_permission");
    }

    static SelectionSession getSession(MinecraftServer server) {
        return SESSIONS.computeIfAbsent(server, ignored -> new SelectionSession());
    }

    static Selection getSelection(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return Selection.empty();
        }
        String dimensionId = player.serverLevel().dimension().location().toString();
        return getSession(server).get(player.getUUID(), dimensionId);
    }

    static void setSelection(ServerPlayer player, Selection selection) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        String dimensionId = player.serverLevel().dimension().location().toString();
        getSession(server).set(player.getUUID(), dimensionId, selection);
        syncSelectionToPlayer(player);
    }

    static void deselect(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        String dimensionId = player.serverLevel().dimension().location().toString();
        getSession(server).deselect(player.getUUID(), dimensionId);
        syncSelectionToPlayer(player);
    }

    static SelectionShapeType getShapeType(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return SelectionShapeType.CUBOID;
        }
        String dimensionId = player.serverLevel().dimension().location().toString();
        return getSession(server).getShapeType(player.getUUID(), dimensionId);
    }

    static void setShapeType(ServerPlayer player, SelectionShapeType shapeType) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        String dimensionId = player.serverLevel().dimension().location().toString();
        SelectionSession session = getSession(server);
        session.setShapeType(player.getUUID(), dimensionId, shapeType);
        session.deselect(player.getUUID(), dimensionId);
        syncSelectionToPlayer(player);
    }

    static List<Selection.Point> getPolyPoints(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return List.of();
        }
        String dimensionId = player.serverLevel().dimension().location().toString();
        return getSession(server).getPolyPoints(player.getUUID(), dimensionId);
    }

    static EditHistory<BlockSnapshot> getEditHistory(MinecraftServer server) {
        return EDIT_HISTORIES.computeIfAbsent(server, ignored -> new EditHistory<>(AlmaEditConfig::maxHistoryDepth));
    }

    static EditClipboard<BlockSnapshot> getEditClipboard(MinecraftServer server) {
        return CLIPBOARDS.computeIfAbsent(server, ignored -> new EditClipboard<>());
    }

    static BrushSession getBrushSession(MinecraftServer server) {
        return BRUSHES.computeIfAbsent(server, ignored -> new BrushSession());
    }

    static TickedEditQueue<BlockSnapshot> getEditQueue(MinecraftServer server) {
        return EDIT_QUEUES.computeIfAbsent(server, ignored -> new TickedEditQueue<>());
    }

    static SchematicStorage getSchematicStorage(MinecraftServer server) {
        return new SchematicStorage(server.getServerDirectory());
    }

    static boolean setSelectionVisible(ServerPlayer player, boolean visible) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        VISIBILITY.computeIfAbsent(server, ignored -> new ConcurrentHashMap<>())
                .put(player.getUUID(), visible);
        syncOverlayToPlayer(player);
        return visible;
    }

    static boolean toggleSelectionVisible(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        Map<UUID, Boolean> byPlayer = VISIBILITY.computeIfAbsent(server, ignored -> new ConcurrentHashMap<>());
        boolean next = !byPlayer.getOrDefault(player.getUUID(), AlmaEditConfig.defaultOverlayVisible());
        byPlayer.put(player.getUUID(), next);
        syncOverlayToPlayer(player);
        return next;
    }

    static boolean setDepthTest(ServerPlayer player, boolean depthTest) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return true;
        }
        DEPTH_TEST.computeIfAbsent(server, ignored -> new ConcurrentHashMap<>())
                .put(player.getUUID(), depthTest);
        syncOverlayToPlayer(player);
        return depthTest;
    }

    static boolean toggleDepthTest(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return true;
        }
        Map<UUID, Boolean> byPlayer = DEPTH_TEST.computeIfAbsent(server, ignored -> new ConcurrentHashMap<>());
        boolean next = !byPlayer.getOrDefault(player.getUUID(), true);
        byPlayer.put(player.getUUID(), next);
        syncOverlayToPlayer(player);
        return next;
    }

    static void syncSelectionToPlayer(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        String dim = player.serverLevel().dimension().location().toString();
        SelectionSession session = getSession(server);
        EditHistory<BlockSnapshot> history = getEditHistory(server);
        SyncSelectionPayload payload = new SyncSelectionPayload(
                dim,
                session.getShapeType(player.getUUID(), dim),
                session.get(player.getUUID(), dim),
                session.getPolyPoints(player.getUUID(), dim),
                history.undoCount(player.getUUID(), dim),
                history.redoCount(player.getUUID(), dim)
        );
        AlmaEditNetwork.sendSelection(player, payload);
    }

    static void syncClipboardToPlayer(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        Optional<ClipboardEntry<BlockSnapshot>> entryOpt = getEditClipboard(server).get(player.getUUID());
        SyncClipboardPreviewPayload payload = entryOpt
                .map(e -> new SyncClipboardPreviewPayload(true, e.offsetX(), e.offsetY(), e.offsetZ(), e.sizeX(), e.sizeY(), e.sizeZ()))
                .orElse(SyncClipboardPreviewPayload.EMPTY);
        AlmaEditNetwork.sendClipboardPreview(player, payload);
    }

    static void syncOverlayToPlayer(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        boolean visible = VISIBILITY.computeIfAbsent(server, ignored -> new ConcurrentHashMap<>())
                .getOrDefault(player.getUUID(), AlmaEditConfig.defaultOverlayVisible());
        boolean depth = DEPTH_TEST.computeIfAbsent(server, ignored -> new ConcurrentHashMap<>())
                .getOrDefault(player.getUUID(), true);
        AlmaEditNetwork.sendOverlayState(player, new SyncOverlayStatePayload(visible, depth));
    }

    static void syncAllToPlayer(ServerPlayer player) {
        syncOverlayToPlayer(player);
        syncSelectionToPlayer(player);
        syncClipboardToPlayer(player);
    }

    static void selectCorner(ServerPlayer player, BlockPos pos, boolean first, Consumer<Component> feedback) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        String dimensionId = player.serverLevel().dimension().location().toString();
        SelectionSession session = getSession(server);
        Selection.Point point = new Selection.Point(pos.getX(), pos.getY(), pos.getZ());
        SelectionShapeType shapeType = session.getShapeType(player.getUUID(), dimensionId);

        if (shapeType == SelectionShapeType.POLY) {
            List<Selection.Point> updated;
            if (first) {
                updated = session.startPoly(player.getUUID(), dimensionId, point);
                session.set(player.getUUID(), dimensionId, Selection.empty().withFirst(point));
                feedback.accept(Component.translatable("message.almaedit.selection.poly_start",
                        point.x(), point.y(), point.z()));
            } else {
                updated = session.addPolyPoint(player.getUUID(), dimensionId, point);
                session.set(player.getUUID(), dimensionId, session.get(player.getUUID(), dimensionId).withSecond(point));
                feedback.accept(Component.translatable("message.almaedit.selection.poly_add",
                        updated.size(), point.x(), point.y(), point.z()));
            }
            syncSelectionToPlayer(player);
            return;
        }

        Selection current = session.get(player.getUUID(), dimensionId);
        Selection updated = first ? current.withFirst(point) : current.withSecond(point);
        session.set(player.getUUID(), dimensionId, updated);
        syncSelectionToPlayer(player);
        feedback.accept(formatSelectionFeedback(updated, point, first));
    }

    /**
     * Executes a pre-validated {@link RegionEditor.PlanResult}: immediately if within sync budget,
     * or enqueued onto the server's {@link TickedEditQueue} when within async budget.
     */
    static EditResult<BlockSnapshot> dispatchPlan(
            ServerPlayer player,
            String opLabel,
            RegionEditor.PlanResult<BlockSnapshot> plan,
            ServerLevelBlockAccess world
    ) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return EditResult.noOp(0L);
        }
        if (plan.immediateResult() != null) {
            return plan.immediateResult();
        }
        String dim = player.serverLevel().dimension().location().toString();
        EditHistory<BlockSnapshot> history = getEditHistory(server);
        int syncLimit = AlmaEditConfig.maxEditVolume();

        if (plan.plannedChanges().size() <= syncLimit && plan.volume() <= syncLimit) {
            EditResult<BlockSnapshot> result = RegionEditor.applyPlan(plan, world, history, player.getUUID(), dim);
            if (result.status() == EditResult.Status.SUCCESS) {
                AlmaEditAudit.logEdit(player, opLabel, "volume=" + plan.volume(), result.changedCount());
                syncSelectionToPlayer(player);
            }
            return result;
        }

        TickedEditQueue<BlockSnapshot> queue = getEditQueue(server);
        if (queue.hasActiveJob(player.getUUID())) {
            return EditResult.jobInProgress();
        }
        EditJob<BlockSnapshot> job = new EditJob<>(
                player.getUUID(),
                dim,
                opLabel,
                plan.plannedChanges(),
                plan.volume(),
                world,
                history,
                true
        );
        if (!queue.submit(job)) {
            return EditResult.jobInProgress();
        }
        return EditResult.queued(plan.plannedChanges().size(), plan.volume());
    }

    public static void handleKeyAction(ServerPlayer player, KeyActionPayload.Action action) {
        if (!hasSelectionPermission(player)) {
            sendError(player, noPermissionMessage());
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        switch (action) {
            case UNDO -> SelectionCommands.executeUndoFromKey(player);
            case REDO -> SelectionCommands.executeRedoFromKey(player);
            case TOGGLE_SELVIS -> {
                boolean visible = toggleSelectionVisible(player);
                player.displayClientMessage(Component.translatable(
                        visible ? "command.almaedit.selvis.shown" : "command.almaedit.selvis.hidden"), true);
            }
            case SCROLL_EXPAND_POS -> handleScrollSelection(player, true, 1);
            case SCROLL_EXPAND_NEG -> handleScrollSelection(player, true, -1);
            case SCROLL_SHIFT_POS -> handleScrollSelection(player, false, 1);
            case SCROLL_SHIFT_NEG -> handleScrollSelection(player, false, -1);
        }
    }

    private static void handleScrollSelection(ServerPlayer player, boolean expand, int amount) {
        Selection selection = getSelection(player);
        if (!selection.isComplete()) {
            return;
        }
        SelectionDirection dir = SelectionDirection.fromLook(player.getYRot(), player.getXRot());
        try {
            Selection updated = expand
                    ? (amount >= 0 ? selection.expand(dir, amount) : selection.contract(dir, -amount))
                    : selection.shift(dir, amount);
            setSelection(player, updated);
            player.displayClientMessage(Component.translatable(
                    expand ? "message.almaedit.scroll.resized" : "message.almaedit.scroll.shifted",
                    dir.canonicalName(), updated.sizeX(), updated.sizeY(), updated.sizeZ()), true);
        } catch (ArithmeticException ignored) {
            sendError(player, Component.translatable("command.almaedit.selection.coord_overflow"));
        }
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        SelectionCommands.register(event.getDispatcher());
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
        if (usesMainHandWand(event)) {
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
            return;
        }
        if (!event.getLevel().isClientSide() && event.getHand() == InteractionHand.MAIN_HAND
                && event.getEntity() instanceof ServerPlayer player) {
            if (tryUseBrush(player, event.getPos())) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
            }
        }
    }

    private static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND
                || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (SelectionWand.isWand(player.getMainHandItem())) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        String itemId = currentMainHandItemId(player);
        if (itemId == null || getBrushSession(server).get(player.getUUID(), itemId).isEmpty()) {
            return;
        }
        HitResult hit = player.pick(BRUSH_REACH_DISTANCE, 0.0F, false);
        if (hit.getType() != HitResult.Type.BLOCK || !(hit instanceof BlockHitResult blockHit)) {
            player.displayClientMessage(Component.translatable("command.almaedit.brush.no_target"), true);
            return;
        }
        if (tryUseBrush(player, blockHit.getBlockPos())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    private static boolean tryUseBrush(ServerPlayer player, BlockPos hitPos) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        String itemId = currentMainHandItemId(player);
        if (itemId == null) {
            return false;
        }
        Optional<BrushSession.BrushBinding> bindingOpt = getBrushSession(server).get(player.getUUID(), itemId);
        if (bindingOpt.isEmpty()) {
            return false;
        }
        if (!hasSelectionPermission(player)) {
            sendError(player, noPermissionMessage());
            return true;
        }
        BrushSession.BrushBinding binding = bindingOpt.get();
        Selection.Point center = new Selection.Point(hitPos.getX(), hitPos.getY(), hitPos.getZ());
        ServerLevelBlockAccess world = new ServerLevelBlockAccess(player.serverLevel());
        long maxVol = AlmaEditConfig.maxAsyncVolume();

        RegionEditor.PlanResult<BlockSnapshot> plan = switch (binding.type()) {
            case SPHERE -> {
                RegionShape shape = new SphereShape(center, binding.radius(), false);
                yield RegionEditor.planShapeEdit(shape, null, binding.pattern(), world, new Random(), maxVol);
            }
            case CYLINDER -> {
                RegionShape shape = new CylinderShape(center, binding.radius(), binding.heightOrIterations(), false);
                yield RegionEditor.planShapeEdit(shape, null, binding.pattern(), world, new Random(), maxVol);
            }
            case SMOOTH -> {
                int r = binding.radius();
                SelectionBounds bounds = new SelectionBounds(
                        (long) center.x() - r, (long) center.y() - r, (long) center.z() - r,
                        (long) center.x() + r + 1L, (long) center.y() + r + 1L, (long) center.z() + r + 1L
                );
                yield RegionEditor.planSmooth(bounds, binding.heightOrIterations(), BlockSnapshot::isAir,
                        BlockSnapshot.of(Blocks.AIR.defaultBlockState()), world, maxVol);
            }
        };

        EditResult<BlockSnapshot> result = dispatchPlan(player, "brush:" + binding.type().name().toLowerCase(), plan, world);
        switch (result.status()) {
            case SUCCESS -> player.displayClientMessage(
                    Component.translatable("command.almaedit.brush.applied", result.changedCount()), true);
            case QUEUED -> player.displayClientMessage(
                    Component.translatable("command.almaedit.async.started", result.changedCount()), true);
            case NO_OP -> player.displayClientMessage(
                    Component.translatable("command.almaedit.brush.no_op"), true);
            case JOB_IN_PROGRESS -> sendError(player, Component.translatable("command.almaedit.async.busy"));
            case VOLUME_EXCEEDED -> sendError(player, Component.translatable("command.almaedit.set.volume_exceeded",
                    result.selectionVolume(), maxVol));
            case INACCESSIBLE -> {
                Selection.Point p = result.failedPoint();
                sendError(player, Component.translatable("command.almaedit.edit.inaccessible", p.x(), p.y(), p.z()));
            }
            case UNSUPPORTED_SOURCE -> {
                Selection.Point p = result.failedPoint();
                sendError(player, Component.translatable("command.almaedit.set.unsupported_source", p.x(), p.y(), p.z()));
            }
            default -> {
            }
        }
        return true;
    }

    static String currentMainHandItemId(ServerPlayer player) {
        ItemStack stack = player.getMainHandItem();
        if (stack.isEmpty()) {
            return null;
        }
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static boolean usesMainHandWand(PlayerInteractEvent event) {
        return SelectionWand.isWand(event.getEntity().getMainHandItem());
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncAllToPlayer(player);
        }
    }

    private static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncAllToPlayer(player);
        }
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
        EditHistory<BlockSnapshot> history = EDIT_HISTORIES.get(server);
        if (history != null) {
            history.removePlayer(player.getUUID());
        }
        EditClipboard<BlockSnapshot> clipboard = CLIPBOARDS.get(server);
        if (clipboard != null) {
            clipboard.removePlayer(player.getUUID());
        }
        BrushSession brushes = BRUSHES.get(server);
        if (brushes != null) {
            brushes.removePlayer(player.getUUID());
        }
        TickedEditQueue<BlockSnapshot> queue = EDIT_QUEUES.get(server);
        if (queue != null) {
            queue.removePlayer(player.getUUID());
        }
        Map<UUID, Boolean> visibility = VISIBILITY.get(server);
        if (visibility != null) {
            visibility.remove(player.getUUID());
        }
        Map<UUID, Boolean> depth = DEPTH_TEST.get(server);
        if (depth != null) {
            depth.remove(player.getUUID());
        }
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        TickedEditQueue<BlockSnapshot> queue = EDIT_QUEUES.get(server);
        if (queue == null || queue.activeCount() == 0) {
            return;
        }
        int budget = AlmaEditConfig.blocksPerTick();
        List<EditJob.Completion<BlockSnapshot>> completions = queue.tick(budget, (job, progress) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(job.playerId());
            if (player != null) {
                player.displayClientMessage(Component.translatable(
                        "command.almaedit.async.progress",
                        job.label(), progress.percent(), progress.completed(), progress.total()), true);
            }
        });
        for (EditJob.Completion<BlockSnapshot> completion : completions) {
            ServerPlayer player = server.getPlayerList().getPlayer(completion.playerId());
            if (completion.result().status() == EditResult.Status.SUCCESS && !completion.cancelled()) {
                if (player != null) {
                    AlmaEditAudit.logEdit(player, completion.label() + "(async)",
                            "volume=" + completion.result().selectionVolume(),
                            completion.result().changedCount());
                    player.sendSystemMessage(Component.translatable(
                            "command.almaedit.async.completed",
                            completion.label(), completion.result().changedCount()));
                    syncSelectionToPlayer(player);
                }
            } else if (player != null) {
                Selection.Point fp = completion.result().failedPoint();
                if (completion.result().status() == EditResult.Status.WRITE_FAILED_ROLLED_BACK && fp != null) {
                    sendError(player, Component.translatable("command.almaedit.edit.write_failed_rolled_back",
                            fp.x(), fp.y(), fp.z()));
                } else if (fp != null) {
                    sendError(player, Component.translatable("command.almaedit.edit.write_failed_rollback_incomplete",
                            fp.x(), fp.y(), fp.z(), completion.result().rollbackFailures()));
                }
            }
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
        EditHistory<BlockSnapshot> history = EDIT_HISTORIES.remove(server);
        if (history != null) {
            history.clear();
        }
        EditClipboard<BlockSnapshot> clipboard = CLIPBOARDS.remove(server);
        if (clipboard != null) {
            clipboard.clear();
        }
        BrushSession brushes = BRUSHES.remove(server);
        if (brushes != null) {
            brushes.clear();
        }
        TickedEditQueue<BlockSnapshot> queue = EDIT_QUEUES.remove(server);
        if (queue != null) {
            queue.clear();
        }
        Map<UUID, Boolean> visibility = VISIBILITY.remove(server);
        if (visibility != null) {
            visibility.clear();
        }
        Map<UUID, Boolean> depth = DEPTH_TEST.remove(server);
        if (depth != null) {
            depth.clear();
        }
    }

    static void sendError(ServerPlayer player, Component message) {
        player.sendSystemMessage(message.copy().withStyle(ChatFormatting.RED));
    }

    static Component formatSelectionFeedback(Selection selection, Selection.Point point, boolean first) {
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
