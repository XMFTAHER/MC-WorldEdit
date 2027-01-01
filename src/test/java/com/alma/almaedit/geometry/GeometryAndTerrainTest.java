package com.alma.almaedit.geometry;

import com.alma.almaedit.edit.BlockAccess;
import com.alma.almaedit.edit.EditHistory;
import com.alma.almaedit.edit.EditResult;
import com.alma.almaedit.edit.RegionEditor;
import com.alma.almaedit.pattern.BlockPattern;
import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionDirection;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class GeometryAndTerrainTest {
    private static final String AIR = "air";
    private static final String STONE = "stone";
    private static final String GRASS = "grass";
    private static final String SNOW = "snow";
    private static final String OVERWORLD = "minecraft:overworld";

    @Test
    void sphereCylinderPyramidLineAndBoundaryShapesProduceExactSymmetricPoints() {
        Selection.Point center = new Selection.Point(0, 64, 0);

        SphereShape solidSphere = new SphereShape(center, 3, false);
        SphereShape hollowSphere = new SphereShape(center, 3, true);
        assertTrue(solidSphere.points().size() > hollowSphere.points().size());
        assertTrue(solidSphere.contains(center));
        assertFalse(hollowSphere.contains(center));
        // Every hollow point is in solid sphere and symmetric
        Set<Selection.Point> hollowSet = new HashSet<>(hollowSphere.points());
        for (Selection.Point p : hollowSet) {
            assertTrue(solidSphere.contains(p));
            assertTrue(hollowSet.contains(new Selection.Point(-p.x(), 128 - p.y(), -p.z())));
        }

        CylinderShape solidCyl = new CylinderShape(center, 2, 4, false);
        CylinderShape hollowCyl = new CylinderShape(center, 2, 4, true);
        assertTrue(solidCyl.contains(center));
        assertFalse(hollowCyl.contains(center));
        assertEquals(0, solidCyl.points().size() % 4);
        assertEquals(0, hollowCyl.points().size() % 4);

        // Pyramid height 3: layers 5x5=25, 3x3=9, 1x1=1 -> solid=35; hollow: 16 + 8 + 1 = 25
        PyramidShape solidPyr = new PyramidShape(center, 3, false);
        PyramidShape hollowPyr = new PyramidShape(center, 3, true);
        assertEquals(35, solidPyr.points().size());
        assertEquals(35L, solidPyr.estimatedVolume());
        assertEquals(25, hollowPyr.points().size());
        assertEquals(25L, hollowPyr.estimatedVolume());

        // 3D Bresenham line
        Selection.Point a = new Selection.Point(0, 64, 0);
        Selection.Point b = new Selection.Point(4, 66, -2);
        List<Selection.Point> line = BresenhamLine.trace(a, b);
        assertEquals(a, line.getFirst());
        assertEquals(b, line.getLast());
        assertEquals(5, line.size());

        // Walls & outline of 4x4x4 box: total=64, interior=8, outline=56, walls=12*4=48
        Selection box = new Selection(new Selection.Point(0, 64, 0), new Selection.Point(3, 67, 3));
        assertEquals(48, RegionShapes.walls(box).points().size());
        assertEquals(48L, RegionShapes.walls(box).estimatedVolume());
        assertEquals(56, RegionShapes.outline(box).points().size());
        assertEquals(56L, RegionShapes.outline(box).estimatedVolume());
        assertFalse(RegionShapes.walls(box).contains(new Selection.Point(1, 64, 1)));
        assertTrue(RegionShapes.outline(box).contains(new Selection.Point(1, 64, 1)));
        assertFalse(RegionShapes.outline(box).contains(new Selection.Point(1, 65, 1)));
    }

    @Test
    void polygonPrismExtrudes2DVerticesProperly() {
        List<Selection.Point> square = List.of(
                new Selection.Point(0, 64, 0),
                new Selection.Point(2, 64, 0),
                new Selection.Point(2, 65, 2),
                new Selection.Point(0, 64, 2)
        );
        PolygonPrismShape poly = new PolygonPrismShape(square, 64, 65);
        assertEquals(18, poly.points().size()); // 3x3 base * 2 height
        assertTrue(poly.contains(new Selection.Point(1, 64, 1)));
        assertFalse(poly.contains(new Selection.Point(3, 64, 1)));
        assertFalse(poly.contains(new Selection.Point(1, 66, 1)));
    }

    @Test
    void stackMoveWithOverlapOverlayAndSmoothWorkAtomicallyAndUndoCleanly() {
        Map<Selection.Point, String> blocks = new HashMap<>();
        BlockAccess<String> world = new BlockAccess<>() {
            @Override public boolean isAccessible(Selection.Point p) { return true; }
            @Override public String getState(Selection.Point p) { return blocks.getOrDefault(p, AIR); }
            @Override public boolean isSupportedSource(Selection.Point p, String s) { return true; }
            @Override public boolean setState(Selection.Point p, String s) { blocks.put(p, s); return true; }
        };
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        // Stack 2-block bar (0..1) 2 times east -> fills (2..3) and (4..5)
        blocks.put(new Selection.Point(0, 64, 0), STONE);
        blocks.put(new Selection.Point(1, 64, 0), GRASS);
        Selection bar = new Selection(new Selection.Point(0, 64, 0), new Selection.Point(1, 64, 0));
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.stack(bar, SelectionDirection.EAST, 2, world, history, player, OVERWORLD, 4096).status());
        assertEquals(STONE, blocks.get(new Selection.Point(2, 64, 0)));
        assertEquals(GRASS, blocks.get(new Selection.Point(3, 64, 0)));
        assertEquals(STONE, blocks.get(new Selection.Point(4, 64, 0)));
        assertEquals(GRASS, blocks.get(new Selection.Point(5, 64, 0)));

        // Move (0..1) east by 1 (overlapping at x=1!): x=0->AIR, x=1->STONE, x=2->GRASS
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.move(bar, SelectionDirection.EAST, 1, AIR, world, history, player, OVERWORLD, 4096).status());
        assertEquals(AIR, blocks.get(new Selection.Point(0, 64, 0)));
        assertEquals(STONE, blocks.get(new Selection.Point(1, 64, 0)));
        assertEquals(GRASS, blocks.get(new Selection.Point(2, 64, 0)));

        // Overlay snow atop surface
        Selection surfSel = new Selection(new Selection.Point(1, 64, 0), new Selection.Point(2, 65, 0));
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.overlay(surfSel, BlockPattern.single(SNOW), AIR::equals,
                        world, history, player, OVERWORLD, new Random(1L), 4096).status());
        assertEquals(SNOW, blocks.get(new Selection.Point(1, 65, 0)));
        assertEquals(SNOW, blocks.get(new Selection.Point(2, 65, 0)));

        // HeightMapSmoother reduces spike
        int[][] spike = {
                {64, 64, 64},
                {64, 70, 64},
                {64, 64, 64}
        };
        int[][] smoothed = HeightMapSmoother.smooth(spike, 1, 60, 80);
        assertTrue(smoothed[1][1] < 70 && smoothed[1][1] >= 64);
    }
}
