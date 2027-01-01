package com.alma.almaedit.edit;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class EditHistory<S> {
    private final Map<UUID, Map<String, EditHistoryEntry<S>>> entries = new ConcurrentHashMap<>();

    public Optional<EditHistoryEntry<S>> get(UUID playerId, String dimensionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        Map<String, EditHistoryEntry<S>> byDimension = entries.get(playerId);
        if (byDimension == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(byDimension.get(dimensionId));
    }

    public void set(UUID playerId, String dimensionId, EditHistoryEntry<S> entry) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        Objects.requireNonNull(entry, "entry");
        entries.computeIfAbsent(playerId, ignored -> new ConcurrentHashMap<>())
                .put(dimensionId, entry);
    }

    public void remove(UUID playerId, String dimensionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        Map<String, EditHistoryEntry<S>> byDimension = entries.get(playerId);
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
}
