package com.alma.almaedit.edit;

import java.util.List;
import java.util.Objects;

public record EditHistoryEntry<S>(List<BlockChange<S>> changes) {
    public EditHistoryEntry {
        Objects.requireNonNull(changes, "changes");
        if (changes.isEmpty()) {
            throw new IllegalArgumentException("Edit history entry must contain at least one change");
        }
        changes = List.copyOf(changes);
    }
}
