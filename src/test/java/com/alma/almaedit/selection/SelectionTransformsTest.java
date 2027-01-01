package com.alma.almaedit.selection;

import com.alma.almaedit.edit.BlockAccess;
import com.alma.almaedit.edit.EditHistory;
import com.alma.almaedit.edit.EditHistoryEntry;
import com.alma.almaedit.edit.BlockChange;
import com.alma.almaedit.edit.EditResult;
import com.alma.almaedit.edit.RegionEditor;
import com.alma.almaedit.geometry.CuboidShape;
import com.alma.almaedit.geometry.SelectionShapeType;
import com.alma.almaedit.pattern.BlockMask;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class SelectionTransformsTest {
    private static final String OVERWORLD = "minecraft:overworld";

    @Test
    void directionParsingAndLookResolutionCoverAllSixAxes() {
        assertEquals(SelectionDirection.NORTH, SelectionDirection.parse("n").orElseThrow());
        assertEquals(SelectionDirection.NORTH, SelectionDirection.parse("NORTH").orElseThrow());
        assertEquals(SelectionDirection.SOUTH, SelectionDirection.parse("south").orElseThrow());
        assertEquals(SelectionDirection.EAST, SelectionDirection.parse("e").orElseThrow());
        assertEquals(SelectionDirection.WEST, SelectionDirection.parse("w").orElseThrow());
        assertEquals(SelectionDirection.UP, SelectionDirection.parse("u").orElseThrow());
        assertEquals(SelectionDirection.DOWN, SelectionDirection.parse("d").orElseThrow());
        assertTrue(SelectionDirection.parse("diagonal").isEmpty());

        // Pitch takes precedence at +/-45 degrees
        assertEquals(SelectionDirection.UP, SelectionDirection.fromLook(0.0F, -60.0F));
        assertEquals(SelectionDirection.DOWN, SelectionDirection.fromLook(180.0F, 60.0F));
        // Horizontal yaw
        assertEquals(SelectionDirection.SOUTH, SelectionDirection.fromLook(0.0F, 0.0F));
        assertEquals(SelectionDirection.WEST, SelectionDirection.fromLook(90.0F, 0.0F));
        assertEquals(SelectionDirection.NORTH, SelectionDirection.fromLook(180.0F, 0.0F));
        assertEquals(SelectionDirection.NORTH, SelectionDirection.fromLook(-180.0F, 0.0F));
        assertEquals(SelectionDirection.EAST, SelectionDirection.fromLook(-90.0F, 0.0F));
        assertEquals(SelectionDirection.EAST, SelectionDirection.fromLook(270.0F, 0.0F));
    }

    @Test
    void expandContractShiftAndVertMaintainExactBoundsAndOverflowSafety() {
        Selection base = new Selection(new Selection.Point(10, 64, 20), new Selection.Point(12, 66, 22)); // 3x3x3

        Selection expEast = base.expand(SelectionDirection.EAST, 4);
        assertEquals(7L, expEast.sizeX());
        assertEquals(16L, expEast.bounds().maxX() - 1L);

        Selection expWest = base.expand(SelectionDirection.WEST, 2);
        assertEquals(5L, expWest.sizeX());
        assertEquals(8L, expWest.bounds().minX());

        Selection expUp = base.expand(SelectionDirection.UP, 5);
        assertEquals(8L, expUp.sizeY());

        Selection vert = base.expandVert(-64, 319);
        assertEquals(-64L, vert.bounds().minY());
        assertEquals(320L, vert.bounds().maxY());
        assertEquals(384L, vert.sizeY());

        // Contract clamps to 1-block thickness instead of inverting
        Selection contracted = base.contract(SelectionDirection.EAST, 10);
        assertEquals(1L, contracted.sizeX());
        assertEquals(12L, contracted.bounds().minX());

        // Shift moves both corners cleanly
        Selection shifted = base.shift(SelectionDirection.NORTH, 5);
        assertEquals(3L, shifted.sizeZ());
        assertEquals(15L, shifted.bounds().minZ());
        assertEquals(18L, shifted.bounds().maxZ());

        // Overflow throws ArithmeticException rather than wrapping silently
        Selection nearEdge = new Selection(
                new Selection.Point(Integer.MAX_VALUE - 1, 0, 0),
                new Selection.Point(Integer.MAX_VALUE, 0, 0));
        assertThrows(ArithmeticException.class, () -> nearEdge.expand(SelectionDirection.EAST, 5));
        assertThrows(ArithmeticException.class, () -> nearEdge.shift(SelectionDirection.EAST, 2));
    }

    @Test
    void sessionTracksDeselectShapeTypesAndPolyPoints() {
        SelectionSession session = new SelectionSession();
        UUID player = UUID.randomUUID();
        Selection sel = new Selection(new Selection.Point(0, 64, 0), new Selection.Point(2, 66, 2));

        session.set(player, OVERWORLD, sel);
        session.setShapeType(player, OVERWORLD, SelectionShapeType.POLY);
        session.startPoly(player, OVERWORLD, new Selection.Point(0, 64, 0));
        session.addPolyPoint(player, OVERWORLD, new Selection.Point(4, 64, 0));
        session.addPolyPoint(player, OVERWORLD, new Selection.Point(2, 66, 4));

        assertEquals(SelectionShapeType.POLY, session.getShapeType(player, OVERWORLD));
        assertEquals(3, session.getPolyPoints(player, OVERWORLD).size());

        session.deselect(player, OVERWORLD);
        assertFalse(session.get(player, OVERWORLD).isComplete());
        assertTrue(session.getPolyPoints(player, OVERWORLD).isEmpty());
        assertEquals(SelectionShapeType.POLY, session.getShapeType(player, OVERWORLD));
    }

    @Test
    void dynamicHistoryCapRespectsConfiguredDepthSupplier() {
        AtomicInteger cap = new AtomicInteger(3);
        EditHistory<String> history = new EditHistory<>(cap::get);
        UUID player = UUID.randomUUID();

        for (int i = 0; i < 5; i++) {
            history.record(player, OVERWORLD, new EditHistoryEntry<>(
                    List.of(new BlockChange<>(new Selection.Point(i, 64, 0), "air", "stone"))));
        }
        assertEquals(3, history.undoCount(player, OVERWORLD));

        cap.set(5);
        for (int i = 5; i < 10; i++) {
            history.record(player, OVERWORLD, new EditHistoryEntry<>(
                    List.of(new BlockChange<>(new Selection.Point(i, 64, 0), "air", "stone"))));
        }
        assertEquals(5, history.undoCount(player, OVERWORLD));
    }

    @Test
    void countAndDistributionAreReadOnlyAndSortedDescending() {
        Map<Selection.Point, String> blocks = new HashMap<>();
        Selection sel = new Selection(new Selection.Point(0, 64, 0), new Selection.Point(1, 64, 2)); // 6 blocks
        blocks.put(new Selection.Point(0, 64, 0), "stone");
        blocks.put(new Selection.Point(1, 64, 0), "stone");
        blocks.put(new Selection.Point(0, 64, 1), "stone");
        blocks.put(new Selection.Point(1, 64, 1), "glass");
        blocks.put(new Selection.Point(0, 64, 2), "glass");
        blocks.put(new Selection.Point(1, 64, 2), "dirt");

        BlockAccess<String> world = new BlockAccess<>() {
            @Override public boolean isAccessible(Selection.Point p) { return true; }
            @Override public String getState(Selection.Point p) { return blocks.getOrDefault(p, "air"); }
            @Override public boolean isSupportedSource(Selection.Point p, String s) { return true; }
            @Override public boolean setState(Selection.Point p, String s) { throw new AssertionError("Read-only"); }
        };

        EditResult<String> countRes = RegionEditor.count(new CuboidShape(sel), BlockMask.exact("stone"), world, 4096);
        assertEquals(EditResult.Status.SUCCESS, countRes.status());
        assertEquals(3, countRes.changedCount());
        assertEquals(6L, countRes.selectionVolume());

        RegionEditor.DistributionResult<String> dist = RegionEditor.distribution(new CuboidShape(sel), world, 4096);
        assertTrue(dist.isSuccess());
        assertEquals(6L, dist.totalBlocks());
        assertEquals("stone", dist.entries().get(0).getKey());
        assertEquals(3, dist.entries().get(0).getValue());
        assertEquals("glass", dist.entries().get(1).getKey());
        assertEquals(2, dist.entries().get(1).getValue());
        assertEquals("dirt", dist.entries().get(2).getKey());
        assertEquals(1, dist.entries().get(2).getValue());
    }
}
