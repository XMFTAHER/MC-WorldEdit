package com.alma.almaedit.edit;

import com.alma.almaedit.selection.Selection;

import java.util.Objects;

public record SelectionSize(
        Status status,
        Selection.Point first,
        Selection.Point second,
        long sizeX,
        long sizeY,
        long sizeZ,
        long volume
) {
    public enum Status {
        MISSING_BOTH,
        MISSING_FIRST,
        MISSING_SECOND,
        COMPLETE,
        OVERFLOW
    }

    public static SelectionSize of(Selection selection) {
        Objects.requireNonNull(selection, "selection");
        Selection.Point first = selection.first();
        Selection.Point second = selection.second();
        if (first == null && second == null) {
            return new SelectionSize(Status.MISSING_BOTH, null, null, 0L, 0L, 0L, 0L);
        }
        if (first == null) {
            return new SelectionSize(Status.MISSING_FIRST, null, second, 0L, 0L, 0L, 0L);
        }
        if (second == null) {
            return new SelectionSize(Status.MISSING_SECOND, first, null, 0L, 0L, 0L, 0L);
        }
        long sizeX = selection.sizeX();
        long sizeY = selection.sizeY();
        long sizeZ = selection.sizeZ();
        try {
            long volume = selection.volume();
            return new SelectionSize(Status.COMPLETE, first, second, sizeX, sizeY, sizeZ, volume);
        } catch (ArithmeticException overflow) {
            return new SelectionSize(Status.OVERFLOW, first, second, sizeX, sizeY, sizeZ, 0L);
        }
    }
}
