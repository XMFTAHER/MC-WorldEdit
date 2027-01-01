package com.alma.almaedit.edit;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;

public final class EditHistory<S> {
    public static final int DEFAULT_MAX_HISTORY = 10;

    private final IntSupplier maxEntriesSupplier;
    private final Map<UUID, Map<String, DimensionHistory<S>>> entries = new ConcurrentHashMap<>();

    public EditHistory() {
        this(DEFAULT_MAX_HISTORY);
    }

    public EditHistory(int maxEntries) {
        if (maxEntries <= 0) {
            throw new IllegalArgumentException("maxEntries must be positive: " + maxEntries);
        }
        this.maxEntriesSupplier = () -> maxEntries;
    }

    public EditHistory(IntSupplier maxEntriesSupplier) {
        this.maxEntriesSupplier = Objects.requireNonNull(maxEntriesSupplier, "maxEntriesSupplier");
    }

    public int maxEntries() {
        int cap = maxEntriesSupplier.getAsInt();
        return Math.max(1, cap);
    }

    public Optional<EditHistoryEntry<S>> get(UUID playerId, String dimensionId) {
        return peekUndo(playerId, dimensionId);
    }

    public Optional<EditHistoryEntry<S>> peekUndo(UUID playerId, String dimensionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        DimensionHistory<S> dim = findDimension(playerId, dimensionId);
        return dim == null ? Optional.empty() : dim.peekUndo();
    }

    public Optional<EditHistoryEntry<S>> peekRedo(UUID playerId, String dimensionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        DimensionHistory<S> dim = findDimension(playerId, dimensionId);
        return dim == null ? Optional.empty() : dim.peekRedo();
    }

    public void set(UUID playerId, String dimensionId, EditHistoryEntry<S> entry) {
        record(playerId, dimensionId, entry);
    }

    public void record(UUID playerId, String dimensionId, EditHistoryEntry<S> entry) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        Objects.requireNonNull(entry, "entry");
        getOrCreateDimension(playerId, dimensionId).record(entry, maxEntries());
    }

    public void moveTopUndoToRedo(UUID playerId, String dimensionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        DimensionHistory<S> dim = findDimension(playerId, dimensionId);
        if (dim != null) {
            dim.moveTopUndoToRedo(maxEntries());
        }
    }

    public void moveTopRedoToUndo(UUID playerId, String dimensionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        DimensionHistory<S> dim = findDimension(playerId, dimensionId);
        if (dim != null) {
            dim.moveTopRedoToUndo(maxEntries());
        }
    }

    public int undoCount(UUID playerId, String dimensionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        DimensionHistory<S> dim = findDimension(playerId, dimensionId);
        return dim == null ? 0 : dim.undoCount();
    }

    public int redoCount(UUID playerId, String dimensionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        DimensionHistory<S> dim = findDimension(playerId, dimensionId);
        return dim == null ? 0 : dim.redoCount();
    }

    public void remove(UUID playerId, String dimensionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        Map<String, DimensionHistory<S>> byDimension = entries.get(playerId);
        if (byDimension != null) {
            byDimension.remove(dimensionId);
        }
    }

    public void removePlayer(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        entries.remove(playerId);
    }

    public void clear() {
        entries.clear();
    }

    private DimensionHistory<S> findDimension(UUID playerId, String dimensionId) {
        Map<String, DimensionHistory<S>> byDimension = entries.get(playerId);
        return byDimension == null ? null : byDimension.get(dimensionId);
    }

    private DimensionHistory<S> getOrCreateDimension(UUID playerId, String dimensionId) {
        return entries.computeIfAbsent(playerId, ignored -> new ConcurrentHashMap<>())
                .computeIfAbsent(dimensionId, ignored -> new DimensionHistory<>());
    }

    private static final class DimensionHistory<S> {
        private final Deque<EditHistoryEntry<S>> undoStack = new ArrayDeque<>();
        private final Deque<EditHistoryEntry<S>> redoStack = new ArrayDeque<>();

        synchronized Optional<EditHistoryEntry<S>> peekUndo() {
            return Optional.ofNullable(undoStack.peekFirst());
        }

        synchronized Optional<EditHistoryEntry<S>> peekRedo() {
            return Optional.ofNullable(redoStack.peekFirst());
        }

        synchronized void record(EditHistoryEntry<S> entry, int cap) {
            undoStack.addFirst(entry);
            while (undoStack.size() > cap) {
                undoStack.removeLast();
            }
            redoStack.clear();
        }

        synchronized void moveTopUndoToRedo(int cap) {
            EditHistoryEntry<S> top = undoStack.pollFirst();
            if (top != null) {
                redoStack.addFirst(top);
                while (redoStack.size() > cap) {
                    redoStack.removeLast();
                }
            }
        }

        synchronized void moveTopRedoToUndo(int cap) {
            EditHistoryEntry<S> top = redoStack.pollFirst();
            if (top != null) {
                undoStack.addFirst(top);
                while (undoStack.size() > cap) {
                    undoStack.removeLast();
                }
            }
        }

        synchronized int undoCount() {
            return undoStack.size();
        }

        synchronized int redoCount() {
            return redoStack.size();
        }
    }
}
