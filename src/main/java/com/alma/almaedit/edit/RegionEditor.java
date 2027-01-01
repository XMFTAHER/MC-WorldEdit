package com.alma.almaedit.edit;

import com.alma.almaedit.selection.Selection;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class RegionEditor {
    public static final long MAX_VOLUME = 4096L;

    private RegionEditor() {
    }

    public static <S> EditResult<S> fill(
            Selection selection,
            S targetState,
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId
    ) {
        return planAndApply(selection, Optional.empty(), targetState, world, history, playerId, dimensionId);
    }

    public static <S> EditResult<S> replace(
            Selection selection,
            S sourceState,
            S targetState,
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId
    ) {
        return planAndApply(selection, Optional.of(sourceState), targetState, world, history, playerId, dimensionId);
    }

    // Fill checks every source. Replace skips non-matches only after checking accessibility.
    private static <S> EditResult<S> planAndApply(
            Selection selection, Optional<S> filter, S targetState, BlockAccess<S> world,
            EditHistory<S> history, UUID playerId, String dimensionId
    ) {
        Objects.requireNonNull(selection, "selection");
        Objects.requireNonNull(targetState, "targetState");
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(history, "history");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");

        if (!selection.isComplete()) {
            return EditResult.incompleteSelection();
        }

        long volume;
        try {
            volume = selection.volume();
        } catch (ArithmeticException overflow) {
            return EditResult.volumeOverflowed();
        }
        if (volume > MAX_VOLUME) {
            return EditResult.volumeExceeded(volume);
        }

        Selection.Point first = selection.first();
        Selection.Point second = selection.second();
        long minX = Math.min(first.x(), second.x());
        long maxX = Math.max(first.x(), second.x());
        long minY = Math.min(first.y(), second.y());
        long maxY = Math.max(first.y(), second.y());
        long minZ = Math.min(first.z(), second.z());
        long maxZ = Math.max(first.z(), second.z());

        int matchedCount = 0;
        List<BlockChange<S>> planned = new ArrayList<>();
        for (long x = minX; x <= maxX; x++) {
            for (long y = minY; y <= maxY; y++) {
                for (long z = minZ; z <= maxZ; z++) {
                    Selection.Point point = new Selection.Point((int) x, (int) y, (int) z);
                    if (!world.isAccessible(point)) {
                        return EditResult.inaccessible(point);
                    }
                    S current = world.getState(point);
                    if (filter.isPresent() && !Objects.equals(current, filter.get())) {
                        continue;
                    }
                    matchedCount++;
                    if (!world.isSupportedSource(point, current)) {
                        return EditResult.unsupportedSource(point);
                    }
                    if (!Objects.equals(current, targetState)) {
                        planned.add(new BlockChange<>(point, current, targetState));
                    }
                }
            }
        }

        if (matchedCount == 0) {
            return EditResult.noMatch(volume);
        }
        if (planned.isEmpty()) {
            return EditResult.noOp(volume);
        }

        List<BlockChange<S>> immutableChanges = List.copyOf(planned);
        EditResult<S> applyResult = applyChanges(world, immutableChanges, volume);
        if (applyResult.status() == EditResult.Status.SUCCESS) {
            history.record(playerId, dimensionId, new EditHistoryEntry<>(immutableChanges));
        }
        return applyResult;
    }

    public static <S> EditResult<S> copy(
            Selection selection,
            Selection.Point origin,
            BlockAccess<S> world,
            EditClipboard<S> clipboard,
            UUID playerId
    ) {
        Objects.requireNonNull(selection, "selection");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(clipboard, "clipboard");
        Objects.requireNonNull(playerId, "playerId");

        if (!selection.isComplete()) {
            return EditResult.incompleteSelection();
        }

        long volume;
        try {
            volume = selection.volume();
        } catch (ArithmeticException overflow) {
            return EditResult.volumeOverflowed();
        }
        if (volume > MAX_VOLUME) {
            return EditResult.volumeExceeded(volume);
        }

        Selection.Point first = selection.first();
        Selection.Point second = selection.second();
        long minX = Math.min(first.x(), second.x());
        long maxX = Math.max(first.x(), second.x());
        long minY = Math.min(first.y(), second.y());
        long maxY = Math.max(first.y(), second.y());
        long minZ = Math.min(first.z(), second.z());
        long maxZ = Math.max(first.z(), second.z());

        int sizeX = (int) (maxX - minX + 1L);
        int sizeY = (int) (maxY - minY + 1L);
        int sizeZ = (int) (maxZ - minZ + 1L);

        List<ClipboardEntry.ClipboardBlock<S>> copied = new ArrayList<>((int) volume);
        for (long x = minX; x <= maxX; x++) {
            for (long y = minY; y <= maxY; y++) {
                for (long z = minZ; z <= maxZ; z++) {
                    Selection.Point point = new Selection.Point((int) x, (int) y, (int) z);
                    if (!world.isAccessible(point)) {
                        return EditResult.inaccessible(point);
                    }
                    S current = world.getState(point);
                    if (!world.isSupportedSource(point, current)) {
                        return EditResult.unsupportedSource(point);
                    }
                    copied.add(new ClipboardEntry.ClipboardBlock<>(
                            (int) (x - minX),
                            (int) (y - minY),
                            (int) (z - minZ),
                            current
                    ));
                }
            }
        }

        long offsetX = minX - (long) origin.x();
        long offsetY = minY - (long) origin.y();
        long offsetZ = minZ - (long) origin.z();
        clipboard.set(playerId, new ClipboardEntry<>(offsetX, offsetY, offsetZ, sizeX, sizeY, sizeZ, copied));
        return EditResult.success(copied.size(), volume);
    }

    public static <S> EditResult<S> paste(
            Selection.Point pasteOrigin,
            BlockAccess<S> world,
            EditClipboard<S> clipboard,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId
    ) {
        Objects.requireNonNull(pasteOrigin, "pasteOrigin");
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(clipboard, "clipboard");
        Objects.requireNonNull(history, "history");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");

        Optional<ClipboardEntry<S>> entryOpt = clipboard.get(playerId);
        if (entryOpt.isEmpty()) {
            return EditResult.noClipboard();
        }
        ClipboardEntry<S> entry = entryOpt.get();
        long volume = entry.volume();
        if (volume > MAX_VOLUME) {
            return EditResult.volumeExceeded(volume);
        }

        long baseMinX = (long) pasteOrigin.x() + entry.offsetX();
        long baseMinY = (long) pasteOrigin.y() + entry.offsetY();
        long baseMinZ = (long) pasteOrigin.z() + entry.offsetZ();

        List<BlockChange<S>> planned = new ArrayList<>();
        for (ClipboardEntry.ClipboardBlock<S> block : entry.blocks()) {
            long tx = baseMinX + block.dx();
            long ty = baseMinY + block.dy();
            long tz = baseMinZ + block.dz();
            if (tx < Integer.MIN_VALUE || tx > Integer.MAX_VALUE
                    || ty < Integer.MIN_VALUE || ty > Integer.MAX_VALUE
                    || tz < Integer.MIN_VALUE || tz > Integer.MAX_VALUE) {
                return EditResult.inaccessible(new Selection.Point(
                        clampToInt(tx), clampToInt(ty), clampToInt(tz)));
            }
            Selection.Point target = new Selection.Point((int) tx, (int) ty, (int) tz);
            if (!world.isAccessible(target)) {
                return EditResult.inaccessible(target);
            }
            S current = world.getState(target);
            if (!world.isSupportedSource(target, current)) {
                return EditResult.unsupportedSource(target);
            }
            if (!Objects.equals(current, block.state())) {
                planned.add(new BlockChange<>(target, current, block.state()));
            }
        }

        if (planned.isEmpty()) {
            return EditResult.noOp(volume);
        }

        List<BlockChange<S>> immutableChanges = List.copyOf(planned);
        EditResult<S> applyResult = applyChanges(world, immutableChanges, volume);
        if (applyResult.status() == EditResult.Status.SUCCESS) {
            history.record(playerId, dimensionId, new EditHistoryEntry<>(immutableChanges));
        }
        return applyResult;
    }

    private static int clampToInt(long value) {
        if (value < Integer.MIN_VALUE) {
            return Integer.MIN_VALUE;
        }
        if (value > Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return (int) value;
    }

    public static <S> EditResult<S> undo(
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId
    ) {
        return replayHistoryEntry(world, history, playerId, dimensionId, true);
    }

    public static <S> EditResult<S> redo(
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId
    ) {
        return replayHistoryEntry(world, history, playerId, dimensionId, false);
    }

    private static <S> EditResult<S> replayHistoryEntry(
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId,
            boolean undoDirection
    ) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(history, "history");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");

        Optional<EditHistoryEntry<S>> entryOpt = undoDirection
                ? history.peekUndo(playerId, dimensionId)
                : history.peekRedo(playerId, dimensionId);
        if (entryOpt.isEmpty()) {
            return EditResult.noHistory();
        }

        List<BlockChange<S>> recorded = entryOpt.get().changes();
        for (BlockChange<S> change : recorded) {
            if (!world.isAccessible(change.point())) {
                return EditResult.inaccessible(change.point());
            }
        }

        Selection.Point firstConflict = null;
        int conflictCount = 0;
        for (BlockChange<S> change : recorded) {
            S current = world.getState(change.point());
            S expected = undoDirection ? change.after() : change.before();
            if (!Objects.equals(current, expected) || !world.isSupportedSource(change.point(), current)) {
                if (firstConflict == null) {
                    firstConflict = change.point();
                }
                conflictCount++;
            }
        }
        if (conflictCount > 0) {
            return EditResult.conflict(firstConflict, conflictCount);
        }

        List<BlockChange<S>> changesToApply;
        if (undoDirection) {
            List<BlockChange<S>> reverseChanges = new ArrayList<>(recorded.size());
            for (int i = recorded.size() - 1; i >= 0; i--) {
                reverseChanges.add(recorded.get(i).reversed());
            }
            changesToApply = List.copyOf(reverseChanges);
        } else {
            changesToApply = recorded;
        }

        EditResult<S> applyResult = applyChanges(world, changesToApply, changesToApply.size());
        if (applyResult.status() == EditResult.Status.SUCCESS) {
            if (undoDirection) {
                history.moveTopUndoToRedo(playerId, dimensionId);
            } else {
                history.moveTopRedoToUndo(playerId, dimensionId);
            }
        }
        return applyResult;
    }

    private static <S> EditResult<S> applyChanges(
            BlockAccess<S> world,
            List<BlockChange<S>> changes,
            long totalVolume
    ) {
        for (int i = 0; i < changes.size(); i++) {
            BlockChange<S> change = changes.get(i);
            if (!tryWrite(world, change.point(), change.after()) || !matches(world, change.point(), change.after())) {
                // A setter can fail after it has already modified the block.
                int rollbackFailures = rollback(world, changes, i);
                if (rollbackFailures == 0) {
                    return EditResult.writeFailedRolledBack(change.point());
                }
                return EditResult.writeFailedRollbackIncomplete(change.point(), rollbackFailures);
            }
        }
        return EditResult.success(changes.size(), totalVolume);
    }

    private static <S> int rollback(BlockAccess<S> world, List<BlockChange<S>> changes, int lastAttempted) {
        int failures = 0;
        for (int i = lastAttempted; i >= 0; i--) {
            BlockChange<S> change = changes.get(i);
            if (matches(world, change.point(), change.before())) {
                continue;
            }
            tryWrite(world, change.point(), change.before());
            if (!matches(world, change.point(), change.before())) {
                failures++;
            }
        }
        return failures;
    }

    private static <S> boolean tryWrite(BlockAccess<S> world, Selection.Point point, S state) {
        try {
            return world.setState(point, state);
        } catch (RuntimeException writeFailure) {
            return false;
        }
    }

    private static <S> boolean matches(BlockAccess<S> world, Selection.Point point, S state) {
        try {
            return Objects.equals(world.getState(point), state);
        } catch (RuntimeException readFailure) {
            return false;
        }
    }
}
