package com.alma.almaedit.selection;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SelectionTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    @Test
    void heightTimesWidthFitsButDepthOverflows() {
        Selection huge = new Selection(new Selection.Point(0, 0, 0),
                new Selection.Point(2_000_000_000, 2_000_000_000, 2));
        assertThrows(ArithmeticException.class, huge::volume);
    }

    @Test
    void selectionIsCompleteOnlyWithBothCorners() {
        Selection.Point point = new Selection.Point(1, 2, 3);

        assertFalse(Selection.empty().isComplete());
        assertFalse(Selection.empty().withFirst(point).isComplete());
        assertFalse(Selection.empty().withSecond(point).isComplete());
        assertTrue(Selection.empty().withFirst(point).withSecond(point).isComplete());
    }

    @Test
    void reversedNegativeCornersSpanEighteenBlocks() {
        Selection area = new Selection(new Selection.Point(12, 65, -3), new Selection.Point(10, 64, -5));

        assertTrue(area.isComplete());
        assertEquals(3L, area.sizeX());
        assertEquals(2L, area.sizeY());
        assertEquals(3L, area.sizeZ());
        assertEquals(18L, area.volume());
    }

    @Test
    void movingFirstOntoSecondLeavesASingleBlock() {
        Selection same = sampleArea().withFirst(new Selection.Point(10, 64, -5));

        assertTrue(same.isComplete());
        assertEquals(1L, same.sizeX());
        assertEquals(1L, same.sizeY());
        assertEquals(1L, same.sizeZ());
        assertEquals(1L, same.volume());
    }

    @Test
    void fullIntRangeAxisIsMeasuredInLong() {
        Selection span = new Selection(new Selection.Point(Integer.MIN_VALUE, 0, 0),
                new Selection.Point(Integer.MAX_VALUE, 0, 0));

        assertEquals(4_294_967_296L, span.sizeX());
        assertEquals(1L, span.sizeY());
        assertEquals(1L, span.sizeZ());
        assertEquals(4_294_967_296L, span.volume());
    }

    @Test
    void largeVolumeIsMultipliedInLong() {
        Selection span = new Selection(new Selection.Point(-65_536, -65_536, 0),
                new Selection.Point(65_535, 65_535, 0));

        assertEquals(131_072L, span.sizeX());
        assertEquals(131_072L, span.sizeY());
        assertEquals(1L, span.sizeZ());
        assertEquals(17_179_869_184L, span.volume());
    }

    @Test
    void volumeOverflowIsReportedInsteadOfWrapping() {
        Selection world = new Selection(
                new Selection.Point(Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE),
                new Selection.Point(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE));

        assertEquals(4_294_967_296L, world.sizeX());
        assertEquals(4_294_967_296L, world.sizeY());
        assertEquals(4_294_967_296L, world.sizeZ());
        assertThrows(ArithmeticException.class, world::volume);
    }

    @Test
    void reselectingFirstKeepsSecondCorner() {
        Selection area = Selection.empty()
                .withSecond(new Selection.Point(10, 64, -5))
                .withFirst(new Selection.Point(12, 65, -3));
        assertTrue(area.isComplete());
        assertEquals(18L, area.volume());

        Selection moved = area.withFirst(new Selection.Point(14, 70, 0));
        assertTrue(moved.isComplete());
        assertEquals(5L, moved.sizeX());
        assertEquals(7L, moved.sizeY());
        assertEquals(6L, moved.sizeZ());
        assertEquals(210L, moved.volume());
    }

    @Test
    void reselectingSecondKeepsFirstCorner() {
        Selection moved = sampleArea().withSecond(new Selection.Point(20, 60, 0));

        assertTrue(moved.isComplete());
        assertEquals(9L, moved.sizeX());
        assertEquals(6L, moved.sizeY());
        assertEquals(4L, moved.sizeZ());
        assertEquals(216L, moved.volume());
    }

    @Test
    void withMethodsLeaveTheOriginalSelectionUnchanged() {
        Selection area = sampleArea();

        area.withFirst(new Selection.Point(14, 70, 0));
        area.withSecond(new Selection.Point(20, 60, 0));

        assertEquals(18L, area.volume());
    }

    @Test
    void sessionReturnsEmptySelectionForMissingEntry() {
        SelectionSession session = new SelectionSession();

        assertFalse(session.get(UUID.randomUUID(), OVERWORLD).isComplete());
    }

    @Test
    void sessionKeepsPlayersAndDimensionsApart() {
        SelectionSession session = new SelectionSession();
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        session.set(alice, OVERWORLD, sampleArea());

        assertTrue(session.get(alice, OVERWORLD).isComplete());
        assertEquals(18L, session.get(alice, OVERWORLD).volume());
        assertFalse(session.get(bob, OVERWORLD).isComplete());
        assertFalse(session.get(alice, NETHER).isComplete());
    }

    @Test
    void sessionRemoveClearsAllDimensionsOfOnePlayer() {
        SelectionSession session = new SelectionSession();
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        session.set(alice, OVERWORLD, sampleArea());
        session.set(alice, NETHER, sampleArea());
        session.set(bob, OVERWORLD, sampleArea());

        session.remove(alice);

        assertFalse(session.get(alice, OVERWORLD).isComplete());
        assertFalse(session.get(alice, NETHER).isComplete());
        assertTrue(session.get(bob, OVERWORLD).isComplete());
    }

    @Test
    void sessionClearReleasesEverySelection() {
        SelectionSession session = new SelectionSession();
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        session.set(alice, OVERWORLD, sampleArea());
        session.set(bob, NETHER, sampleArea());

        session.clear();

        assertFalse(session.get(alice, OVERWORLD).isComplete());
        assertFalse(session.get(bob, NETHER).isComplete());
    }

    @Test
    void sessionInstancesDoNotShareSelections() {
        SelectionSession first = new SelectionSession();
        SelectionSession second = new SelectionSession();
        UUID alice = UUID.randomUUID();
        first.set(alice, OVERWORLD, sampleArea());

        assertTrue(first.get(alice, OVERWORLD).isComplete());
        assertFalse(second.get(alice, OVERWORLD).isComplete());
    }

    private static Selection sampleArea() {
        return Selection.empty()
                .withFirst(new Selection.Point(12, 65, -3))
                .withSecond(new Selection.Point(10, 64, -5));
    }
}
