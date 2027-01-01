package com.alma.almaedit.async;

import com.alma.almaedit.edit.BlockAccess;
import com.alma.almaedit.edit.BlockChange;
import com.alma.almaedit.edit.EditHistory;
import com.alma.almaedit.edit.EditHistoryEntry;
import com.alma.almaedit.edit.EditResult;
import com.alma.almaedit.selection.Selection;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Pure-Java stateful chunked edit job that applies a pre-validated list of {@link BlockChange}s
 * across multiple ticks, supporting atomic rollback on failure or explicit {@code //cancel}.
 */
public final class EditJob<S> {
    public record Progress(int completed, int total, int percent) {
    }

    public record Completion<S>(
            UUID playerId,
            String dimensionId,
            String label,
            boolean cancelled,
            EditResult<S> result
    ) {
    }

    private final UUID playerId;
    private final String dimensionId;
    private final String label;
    private final List<BlockChange<S>> changes;
    private final long selectionVolume;
    private final BlockAccess<S> world;
    private final EditHistory<S> history;
    private final boolean recordHistory;

    private int nextIndex = 0;
    private boolean done = false;

    public EditJob(
            UUID playerId,
            String dimensionId,
            String label,
            List<BlockChange<S>> changes,
            long selectionVolume,
            BlockAccess<S> world,
            EditHistory<S> history,
            boolean recordHistory
    ) {
        this.playerId = Objects.requireNonNull(playerId, "playerId");
        this.dimensionId = Objects.requireNonNull(dimensionId, "dimensionId");
        this.label = Objects.requireNonNull(label, "label");
        this.changes = List.copyOf(Objects.requireNonNull(changes, "changes"));
        if (this.changes.isEmpty()) {
            throw new IllegalArgumentException("EditJob requires at least one change");
        }
        this.selectionVolume = selectionVolume;
        this.world = Objects.requireNonNull(world, "world");
        this.history = Objects.requireNonNull(history, "history");
        this.recordHistory = recordHistory;
    }

    public UUID playerId() {
        return playerId;
    }

    public String dimensionId() {
        return dimensionId;
    }

    public String label() {
        return label;
    }

    public boolean isDone() {
        return done;
    }

    public Progress progress() {
        int total = changes.size();
        int pct = total == 0 ? 100 : (int) ((nextIndex * 100L) / total);
        return new Progress(nextIndex, total, pct);
    }

    /**
     * Executes up to {@code budget} block writes. Returns {@code null} while still running,
     * or a {@link Completion} when finished or failed.
     */
    public Completion<S> step(int budget) {
        if (done) {
            return null;
        }
        if (budget <= 0) {
            throw new IllegalArgumentException("budget must be positive: " + budget);
        }
        int limit = Math.min(changes.size(), nextIndex + budget);
        for (int i = nextIndex; i < limit; i++) {
            BlockChange<S> change = changes.get(i);
            if (!tryWrite(change.point(), change.after()) || !matches(change.point(), change.after())) {
                int rollbackFailures = rollback(i);
                done = true;
                EditResult<S> fail = rollbackFailures == 0
                        ? EditResult.writeFailedRolledBack(change.point())
                        : EditResult.writeFailedRollbackIncomplete(change.point(), rollbackFailures);
                return new Completion<>(playerId, dimensionId, label, false, fail);
            }
            nextIndex = i + 1;
        }
        if (nextIndex >= changes.size()) {
            done = true;
            if (recordHistory) {
                history.record(playerId, dimensionId, new EditHistoryEntry<>(changes));
            }
            return new Completion<>(playerId, dimensionId, label, false,
                    EditResult.success(changes.size(), selectionVolume));
        }
        return null;
    }

    /**
     * Immediately aborts the job and rolls back every block applied so far in reverse order.
     */
    public Completion<S> cancel() {
        if (done) {
            return null;
        }
        int applied = nextIndex;
        int rollbackFailures = applied > 0 ? rollback(applied - 1) : 0;
        done = true;
        EditResult<S> result = rollbackFailures == 0
                ? EditResult.success(applied, selectionVolume)
                : EditResult.writeFailedRollbackIncomplete(changes.get(applied - 1).point(), rollbackFailures);
        return new Completion<>(playerId, dimensionId, label, true, result);
    }

    private int rollback(int lastIndex) {
        int failures = 0;
        for (int i = lastIndex; i >= 0; i--) {
            BlockChange<S> change = changes.get(i);
            if (matches(change.point(), change.before())) {
                continue;
            }
            tryWrite(change.point(), change.before());
            if (!matches(change.point(), change.before())) {
                failures++;
            }
        }
        return failures;
    }

    private boolean tryWrite(Selection.Point point, S state) {
        try {
            return world.setState(point, state);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean matches(Selection.Point point, S state) {
        try {
            return Objects.equals(world.getState(point), state);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
