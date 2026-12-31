package com.alma.almaedit.selection;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SelectionSession {
    private final Map<UUID, Map<String, Selection>> selections = new ConcurrentHashMap<>();

    public Selection get(UUID playerId, String dimensionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        Map<String, Selection> byDimension = selections.get(playerId);
        if (byDimension == null) {
            return Selection.empty();
        }
        return byDimension.getOrDefault(dimensionId, Selection.empty());
    }

    public void set(UUID playerId, String dimensionId, Selection selection) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        Objects.requireNonNull(selection, "selection");
        selections.computeIfAbsent(playerId, ignored -> new ConcurrentHashMap<>())
                .put(dimensionId, selection);
    }

    public void remove(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        selections.remove(playerId);
    }

    public void clear() {
        selections.clear();
    }
}
