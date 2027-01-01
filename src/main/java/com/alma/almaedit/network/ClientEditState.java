package com.alma.almaedit.network;

import com.alma.almaedit.geometry.SelectionShapeType;
import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionBounds;

import java.util.List;

/**
 * Pure-data client-side cache populated exclusively via S2C network payloads.
 * Contains zero {@code net.minecraft.*} references so it is safe to reference from shared network code
 * and testable in pure-Java JUnit tests.
 */
public final class ClientEditState {
    public record ClipboardPreview(long offsetX, long offsetY, long offsetZ, int sizeX, int sizeY, int sizeZ) {
        public SelectionBounds targetBoundsAt(Selection.Point pasteOrigin) {
            long minX = (long) pasteOrigin.x() + offsetX;
            long minY = (long) pasteOrigin.y() + offsetY;
            long minZ = (long) pasteOrigin.z() + offsetZ;
            return new SelectionBounds(minX, minY, minZ, minX + sizeX, minY + sizeY, minZ + sizeZ);
        }
    }

    private static volatile String dimensionId = "";
    private static volatile Selection selection = Selection.empty();
    private static volatile SelectionShapeType shapeType = SelectionShapeType.CUBOID;
    private static volatile List<Selection.Point> polyPoints = List.of();
    private static volatile int undoCount = 0;
    private static volatile int redoCount = 0;
    private static volatile ClipboardPreview clipboardPreview = null;
    private static volatile boolean overlayVisible = true;
    private static volatile boolean depthTest = true;

    private ClientEditState() {
    }

    public static void applySelection(
            String newDimensionId,
            SelectionShapeType newShapeType,
            Selection newSelection,
            List<Selection.Point> newPolyPoints,
            int newUndoCount,
            int newRedoCount
    ) {
        dimensionId = newDimensionId;
        shapeType = newShapeType;
        selection = newSelection;
        polyPoints = List.copyOf(newPolyPoints);
        undoCount = newUndoCount;
        redoCount = newRedoCount;
    }

    public static void applyClipboardPreview(ClipboardPreview preview) {
        clipboardPreview = preview;
    }

    public static void applyOverlayState(boolean visible, boolean depth) {
        overlayVisible = visible;
        depthTest = depth;
    }

    public static void clear() {
        dimensionId = "";
        selection = Selection.empty();
        shapeType = SelectionShapeType.CUBOID;
        polyPoints = List.of();
        undoCount = 0;
        redoCount = 0;
        clipboardPreview = null;
        overlayVisible = true;
        depthTest = true;
    }

    public static String dimensionId() {
        return dimensionId;
    }

    public static Selection selection() {
        return selection;
    }

    public static SelectionShapeType shapeType() {
        return shapeType;
    }

    public static List<Selection.Point> polyPoints() {
        return polyPoints;
    }

    public static int undoCount() {
        return undoCount;
    }

    public static int redoCount() {
        return redoCount;
    }

    public static ClipboardPreview clipboardPreview() {
        return clipboardPreview;
    }

    public static boolean overlayVisible() {
        return overlayVisible;
    }

    public static boolean depthTest() {
        return depthTest;
    }
}
