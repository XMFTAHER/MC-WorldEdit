package com.alma.almaedit.geometry;

import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionBounds;

import java.util.List;

/**
 * Pure-Java 3D discrete block shape abstraction used uniformly by selection edits and geometry commands.
 */
public interface RegionShape {
    /**
     * Upper-bound or exact count of blocks in the shape for budget pre-checks without allocating points.
     * Throws {@link ArithmeticException} if the bounding volume overflows {@code long}.
     */
    long estimatedVolume();

    SelectionBounds boundingBox();

    boolean contains(Selection.Point point);

    /**
     * Materializes all integer block coordinates inside this shape in deterministic order.
     */
    List<Selection.Point> points();
}
