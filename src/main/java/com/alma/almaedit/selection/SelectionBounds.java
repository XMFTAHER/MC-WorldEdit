package com.alma.almaedit.selection;

import java.util.Objects;

/**
 * Immutable half-open block bounds {@code [minX, maxX) x [minY, maxY) x [minZ, maxZ)}
 * computed in {@code long} so upper edges never overflow even at {@link Integer#MAX_VALUE}.
 */
public record SelectionBounds(long minX, long minY, long minZ, long maxX, long maxY, long maxZ) {
    public SelectionBounds {
        if (maxX < minX || maxY < minY || maxZ < minZ) {
            throw new IllegalArgumentException("Bounds upper edge must not be less than lower edge");
        }
    }

    public static SelectionBounds ofPoint(Selection.Point point) {
        Objects.requireNonNull(point, "point");
        long x = point.x();
        long y = point.y();
        long z = point.z();
        return new SelectionBounds(x, y, z, x + 1L, y + 1L, z + 1L);
    }

    public static SelectionBounds of(Selection.Point first, Selection.Point second) {
        Objects.requireNonNull(first, "first");
        Objects.requireNonNull(second, "second");
        long minX = Math.min((long) first.x(), (long) second.x());
        long minY = Math.min((long) first.y(), (long) second.y());
        long minZ = Math.min((long) first.z(), (long) second.z());
        long maxX = Math.max((long) first.x(), (long) second.x()) + 1L;
        long maxY = Math.max((long) first.y(), (long) second.y()) + 1L;
        long maxZ = Math.max((long) first.z(), (long) second.z()) + 1L;
        return new SelectionBounds(minX, minY, minZ, maxX, maxY, maxZ);
    }

    public static SelectionBounds of(Selection selection) {
        Objects.requireNonNull(selection, "selection");
        if (!selection.isComplete()) {
            throw new IllegalStateException("Selection is incomplete");
        }
        return of(selection.first(), selection.second());
    }

    public long sizeX() {
        return maxX - minX;
    }

    public long sizeY() {
        return maxY - minY;
    }

    public long sizeZ() {
        return maxZ - minZ;
    }

    /**
     * Precomputed overlay boxes for a selection snapshot (at most three boxes:
     * first corner, second corner, and full region when complete).
     */
    public record OverlayGeometry(SelectionBounds first, SelectionBounds second, SelectionBounds region) {
        public static final OverlayGeometry EMPTY = new OverlayGeometry(null, null, null);

        public static OverlayGeometry from(Selection selection) {
            Objects.requireNonNull(selection, "selection");
            Selection.Point p1 = selection.first();
            Selection.Point p2 = selection.second();
            if (p1 == null && p2 == null) {
                return EMPTY;
            }
            SelectionBounds firstBox = p1 != null ? ofPoint(p1) : null;
            SelectionBounds secondBox = p2 != null ? ofPoint(p2) : null;
            SelectionBounds regionBox = (p1 != null && p2 != null) ? of(p1, p2) : null;
            return new OverlayGeometry(firstBox, secondBox, regionBox);
        }

        public boolean isEmpty() {
            return first == null && second == null && region == null;
        }
    }
}
