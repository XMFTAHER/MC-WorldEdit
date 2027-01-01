package com.alma.almaedit.selection;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SelectionBoundsTest {

    @Test
    void reversedNegativeCoordinatesProduceHalfOpenBounds() {
        Selection selection = new Selection(
                new Selection.Point(12, 65, -3),
                new Selection.Point(10, 64, -5)
        );

        SelectionBounds bounds = SelectionBounds.of(selection);

        assertEquals(10L, bounds.minX());
        assertEquals(64L, bounds.minY());
        assertEquals(-5L, bounds.minZ());
        assertEquals(13L, bounds.maxX());
        assertEquals(66L, bounds.maxY());
        assertEquals(-2L, bounds.maxZ());
        assertEquals(3L, bounds.sizeX());
        assertEquals(2L, bounds.sizeY());
        assertEquals(3L, bounds.sizeZ());
        assertEquals(18L, selection.volume());
    }

    @Test
    void samePointProducesSingleBlockOuterEdge() {
        Selection.Point point = new Selection.Point(10, 64, -5);
        Selection selection = new Selection(point, point);

        SelectionBounds bounds = SelectionBounds.of(selection);

        assertEquals(10L, bounds.minX());
        assertEquals(64L, bounds.minY());
        assertEquals(-5L, bounds.minZ());
        assertEquals(11L, bounds.maxX());
        assertEquals(65L, bounds.maxY());
        assertEquals(-4L, bounds.maxZ());
        assertEquals(1L, bounds.sizeX());
        assertEquals(1L, bounds.sizeY());
        assertEquals(1L, bounds.sizeZ());
    }

    @Test
    void maxIntUpperBoundDoesNotWrapAround() {
        Selection.Point extreme = new Selection.Point(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
        Selection selection = new Selection(extreme, extreme);

        SelectionBounds bounds = SelectionBounds.of(selection);

        assertEquals(Integer.MAX_VALUE, bounds.minX());
        assertEquals(Integer.MAX_VALUE, bounds.minY());
        assertEquals(Integer.MAX_VALUE, bounds.minZ());
        assertEquals(2_147_483_648L, bounds.maxX());
        assertEquals(2_147_483_648L, bounds.maxY());
        assertEquals(2_147_483_648L, bounds.maxZ());

        SelectionBounds pointBounds = SelectionBounds.ofPoint(extreme);
        assertEquals(2_147_483_648L, pointBounds.maxX());
        assertEquals(2_147_483_648L, pointBounds.maxY());
        assertEquals(2_147_483_648L, pointBounds.maxZ());
    }

    @Test
    void fullIntRangeSpanUsesLongBounds() {
        Selection selection = new Selection(
                new Selection.Point(Integer.MIN_VALUE, 0, -1),
                new Selection.Point(Integer.MAX_VALUE, 0, -1)
        );

        SelectionBounds bounds = SelectionBounds.of(selection);

        assertEquals((long) Integer.MIN_VALUE, bounds.minX());
        assertEquals(2_147_483_648L, bounds.maxX());
        assertEquals(4_294_967_296L, bounds.sizeX());
    }

    @Test
    void incompleteSelectionIsRejectedByOf() {
        Selection.Point point = new Selection.Point(1, 2, 3);

        assertThrows(IllegalStateException.class, () -> SelectionBounds.of(Selection.empty()));
        assertThrows(IllegalStateException.class, () -> SelectionBounds.of(Selection.empty().withFirst(point)));
        assertThrows(IllegalStateException.class, () -> SelectionBounds.of(Selection.empty().withSecond(point)));
    }

    @Test
    void singleSecondPointCreatesOnlySecondMarkerWithoutInventingFirst() {
        Selection onlySecond = Selection.empty().withSecond(new Selection.Point(4, 70, -8));

        SelectionBounds.OverlayGeometry geometry = SelectionBounds.OverlayGeometry.from(onlySecond);

        assertFalse(geometry.isEmpty());
        assertNull(geometry.first());
        assertNotNull(geometry.second());
        assertNull(geometry.region());
        assertEquals(new SelectionBounds(4L, 70L, -8L, 5L, 71L, -7L), geometry.second());
    }

    @Test
    void singleFirstPointCreatesOnlyFirstMarker() {
        Selection onlyFirst = Selection.empty().withFirst(new Selection.Point(-3, 64, 9));

        SelectionBounds.OverlayGeometry geometry = SelectionBounds.OverlayGeometry.from(onlyFirst);

        assertFalse(geometry.isEmpty());
        assertEquals(new SelectionBounds(-3L, 64L, 9L, -2L, 65L, 10L), geometry.first());
        assertNull(geometry.second());
        assertNull(geometry.region());
    }

    @Test
    void emptySelectionProducesEmptyOverlayGeometry() {
        SelectionBounds.OverlayGeometry geometry = SelectionBounds.OverlayGeometry.from(Selection.empty());

        assertTrue(geometry.isEmpty());
        assertNull(geometry.first());
        assertNull(geometry.second());
        assertNull(geometry.region());
    }

    @Test
    void completeSelectionProducesBothMarkersAndRegionBox() {
        Selection selection = new Selection(
                new Selection.Point(12, 65, -3),
                new Selection.Point(10, 64, -5)
        );

        SelectionBounds.OverlayGeometry geometry = SelectionBounds.OverlayGeometry.from(selection);

        assertFalse(geometry.isEmpty());
        assertEquals(new SelectionBounds(12L, 65L, -3L, 13L, 66L, -2L), geometry.first());
        assertEquals(new SelectionBounds(10L, 64L, -5L, 11L, 65L, -4L), geometry.second());
        assertEquals(new SelectionBounds(10L, 64L, -5L, 13L, 66L, -2L), geometry.region());
    }

    @Test
    void reselectingCornerReplacesGeometryWithoutStaleEdges() {
        Selection initial = new Selection(
                new Selection.Point(12, 65, -3),
                new Selection.Point(10, 64, -5)
        );
        Selection moved = initial.withFirst(new Selection.Point(8, 60, -7));

        SelectionBounds.OverlayGeometry geometry = SelectionBounds.OverlayGeometry.from(moved);

        assertEquals(new SelectionBounds(8L, 60L, -7L, 9L, 61L, -6L), geometry.first());
        assertEquals(new SelectionBounds(10L, 64L, -5L, 11L, 65L, -4L), geometry.second());
        assertEquals(new SelectionBounds(8L, 60L, -7L, 11L, 65L, -4L), geometry.region());
    }
}
