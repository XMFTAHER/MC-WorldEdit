package com.alma.almaedit.edit;

import com.alma.almaedit.selection.Selection;

import java.util.Objects;

public record BlockChange<S>(Selection.Point point, S before, S after) {
    public BlockChange {
        Objects.requireNonNull(point, "point");
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(after, "after");
    }

    public BlockChange<S> reversed() {
        return new BlockChange<>(point, after, before);
    }
}
