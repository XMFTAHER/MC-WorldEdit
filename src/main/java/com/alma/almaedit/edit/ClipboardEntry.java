package com.alma.almaedit.edit;

import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionBounds;
import com.alma.almaedit.selection.SelectionDirection;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * Immutable snapshot of copied blocks with the offset from the copy origin to the region's minimum corner,
 * plus an optional {@code copyOrigin} so {@code //paste -o} can restore back to its original world coordinates.
 */
public record ClipboardEntry<S>(
        long offsetX,
        long offsetY,
        long offsetZ,
        int sizeX,
        int sizeY,
        int sizeZ,
        List<ClipboardBlock<S>> blocks,
        Selection.Point copyOrigin
) {
    public record ClipboardBlock<S>(int dx, int dy, int dz, S state) {
        public ClipboardBlock {
            Objects.requireNonNull(state, "state");
            if (dx < 0 || dy < 0 || dz < 0) {
                throw new IllegalArgumentException("Relative clipboard coordinates must be non-negative");
            }
        }
    }

    public ClipboardEntry(
            long offsetX,
            long offsetY,
            long offsetZ,
            int sizeX,
            int sizeY,
            int sizeZ,
            List<ClipboardBlock<S>> blocks
    ) {
        this(offsetX, offsetY, offsetZ, sizeX, sizeY, sizeZ, blocks, null);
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

    /**
     * Rotates the clipboard clockwise around the Y axis by a multiple of 90 degrees
     * (matching Minecraft's +X = East, +Z = South coordinate system where +X rotates to +Z).
     */
    public ClipboardEntry<S> rotated(int clockwiseDegrees, UnaryOperator<S> stateRotator) {
        Objects.requireNonNull(stateRotator, "stateRotator");
        if (clockwiseDegrees % 90 != 0) {
            throw new IllegalArgumentException("Rotation degrees must be a multiple of 90: " + clockwiseDegrees);
        }
        int steps = ((clockwiseDegrees / 90) % 4 + 4) % 4;
        if (steps == 0) {
            return this;
        }
        ClipboardEntry<S> current = this;
        for (int i = 0; i < steps; i++) {
            current = current.rotate90Clockwise(stateRotator);
        }
        return current;
    }

    private ClipboardEntry<S> rotate90Clockwise(UnaryOperator<S> stateRotator) {
        long newOffsetX = -(offsetZ + (long) sizeZ - 1L);
        long newOffsetZ = offsetX;
        int newSizeX = sizeZ;
        int newSizeZ = sizeX;

        List<ClipboardBlock<S>> rotatedBlocks = new ArrayList<>(blocks.size());
        for (ClipboardBlock<S> block : blocks) {
            int newDx = (sizeZ - 1) - block.dz();
            int newDz = block.dx();
            S newState = Objects.requireNonNull(stateRotator.apply(block.state()), "stateRotator returned null");
            rotatedBlocks.add(new ClipboardBlock<>(newDx, block.dy(), newDz, newState));
        }
        return new ClipboardEntry<>(newOffsetX, offsetY, newOffsetZ, newSizeX, sizeY, newSizeZ, rotatedBlocks, copyOrigin);
    }

    /**
     * Mirrors the clipboard across the plane perpendicular to {@code axis} passing through the copy origin.
     */
    public ClipboardEntry<S> flipped(SelectionDirection.Axis axis, UnaryOperator<S> stateMirror) {
        Objects.requireNonNull(axis, "axis");
        Objects.requireNonNull(stateMirror, "stateMirror");

        long newOffsetX = axis == SelectionDirection.Axis.X ? -(offsetX + (long) sizeX - 1L) : offsetX;
        long newOffsetY = axis == SelectionDirection.Axis.Y ? -(offsetY + (long) sizeY - 1L) : offsetY;
        long newOffsetZ = axis == SelectionDirection.Axis.Z ? -(offsetZ + (long) sizeZ - 1L) : offsetZ;

        List<ClipboardBlock<S>> flippedBlocks = new ArrayList<>(blocks.size());
        for (ClipboardBlock<S> block : blocks) {
            int newDx = axis == SelectionDirection.Axis.X ? (sizeX - 1) - block.dx() : block.dx();
            int newDy = axis == SelectionDirection.Axis.Y ? (sizeY - 1) - block.dy() : block.dy();
            int newDz = axis == SelectionDirection.Axis.Z ? (sizeZ - 1) - block.dz() : block.dz();
            S newState = Objects.requireNonNull(stateMirror.apply(block.state()), "stateMirror returned null");
            flippedBlocks.add(new ClipboardBlock<>(newDx, newDy, newDz, newState));
        }
        return new ClipboardEntry<>(newOffsetX, newOffsetY, newOffsetZ, sizeX, sizeY, sizeZ, flippedBlocks, copyOrigin);
    }
}
