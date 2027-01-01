package com.alma.almaedit.geometry;

import com.alma.almaedit.edit.BlockSnapshot;
import com.alma.almaedit.pattern.BlockPattern;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks remote brushes bound per player and item registry ID (e.g. {@code minecraft:wooden_shovel}).
 */
public final class BrushSession {
    public enum BrushType {
        SPHERE,
        CYLINDER,
        SMOOTH
    }

    public record BrushBinding(
            BrushType type,
            BlockPattern<BlockSnapshot> pattern,
            String patternLabel,
            int radius,
            int heightOrIterations
    ) {
    }

    private final Map<UUID, Map<String, BrushBinding>> bindings = new ConcurrentHashMap<>();

    public void bind(UUID playerId, String itemId, BrushBinding binding) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(itemId, "itemId");
        Objects.requireNonNull(binding, "binding");
        bindings.computeIfAbsent(playerId, ignored -> new ConcurrentHashMap<>()).put(itemId, binding);
    }

    public Optional<BrushBinding> get(UUID playerId, String itemId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(itemId, "itemId");
        Map<String, BrushBinding> byItem = bindings.get(playerId);
        return byItem == null ? Optional.empty() : Optional.ofNullable(byItem.get(itemId));
    }

    public boolean unbind(UUID playerId, String itemId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(itemId, "itemId");
        Map<String, BrushBinding> byItem = bindings.get(playerId);
        return byItem != null && byItem.remove(itemId) != null;
    }

    public void removePlayer(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        bindings.remove(playerId);
    }

    public void clear() {
        bindings.clear();
    }
}
