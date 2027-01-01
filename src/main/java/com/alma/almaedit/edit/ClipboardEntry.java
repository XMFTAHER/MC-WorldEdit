package com.alma.almaedit.edit;

import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionBounds;

import java.util.List;
import java.util.Objects;

/**
 * Immutable snapshot of copied blocks with the offset from the copy origin to the region's minimum corner.
 */
public record ClipboardEntry<S>(
        long offsetX,
        long offsetY,
        long offsetZ,
        int sizeX,
        int sizeY,
        int sizeZ,
        List<ClipboardBlock<S>> blocks
) {
    public record ClipboardBlock<S>(int dx, int dy, int dz, S state) {
        public ClipboardBlock {
            Objects.requireNonNull(state, "state");
            if (dx < 0 || dy < 0 || dz < 0) {
                throw new IllegalArgumentException("Relative clipboard coordinates must be non-negative");
            }
        }
    }

    public ClipboardEntry {
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            throw new IllegalArgumentException("Clipboard dimensions must be positive");
        }
        Objects.requireNonNull(blocks, "blocks");
        blocks = List.copyOf(blocks);
    }

    public long volume() {
        return (long) sizeX * (long) sizeY * (long) sizeZ;
    }

    /**
     * Half-open target bounds when pasted from {@code pasteOrigin}, computed in {@code long} to avoid overflow.
     */
    public SelectionBounds targetBoundsAt(Selection.Point pasteOrigin) {
        Objects.requireNonNull(pasteOrigin, "pasteOrigin");
        long minX = (long) pasteOrigin.x() + offsetX;
        long minY = (long) pasteOrigin.y() + offsetY;
        long minZ = (long) pasteOrigin.z() + offsetZ;
        return new SelectionBounds(minX, minY, minZ, minX + sizeX, minY + sizeY, minZ + sizeZ);
    }
}
