package com.alma.almaedit.edit;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class EditClipboard<S> {
    private final Map<UUID, ClipboardEntry<S>> entries = new ConcurrentHashMap<>();

    public Optional<ClipboardEntry<S>> get(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return Optional.ofNullable(entries.get(playerId));
    }

    public void set(UUID playerId, ClipboardEntry<S> entry) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(entry, "entry");
        entries.put(playerId, entry);
    }

    public void removePlayer(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        entries.remove(playerId);
    }

    public void clear() {
        entries.clear();
    }
}
