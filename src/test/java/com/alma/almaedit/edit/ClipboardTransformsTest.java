package com.alma.almaedit.edit;

import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionDirection;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ClipboardTransformsTest {
    private static final String AIR = "minecraft:air";
    private static final String STONE = "minecraft:stone";
    private static final String GLASS = "minecraft:glass";
    private static final String OVERWORLD = "minecraft:overworld";

    @Test
    void fourClockwise90RotationsReturnExactOriginalGeometryAndStates() {
        ClipboardEntry<String> entry = new ClipboardEntry<>(
                2L, 0L, -5L, 3, 2, 4,
                List.of(
                        new ClipboardEntry.ClipboardBlock<>(0, 0, 0, "north"),
                        new ClipboardEntry.ClipboardBlock<>(2, 1, 3, "east")
                ),
                new Selection.Point(10, 64, 10)
        );

        var rotState = (java.util.function.UnaryOperator<String>) s -> switch (s) {
            case "north" -> "east";
            case "east" -> "south";
            case "south" -> "west";
            case "west" -> "north";
            default -> s;
        };

        ClipboardEntry<String> r1 = entry.rotated(90, rotState);
        assertEquals(4, r1.sizeX());
        assertEquals(2, r1.sizeY());
        assertEquals(3, r1.sizeZ());
        assertEquals(2L, r1.offsetX());
        assertEquals(2L, r1.offsetZ());

        ClipboardEntry<String> r4 = r1.rotated(90, rotState).rotated(90, rotState).rotated(90, rotState);
        assertEquals(entry, r4);

        // Negative 90 equals 270 clockwise
        assertEquals(entry.rotated(270, rotState), entry.rotated(-90, rotState));
        assertThrows(IllegalArgumentException.class, () -> entry.rotated(45, rotState));
    }

    @Test
    void doubleFlipOnAnyAxisReturnsExactOriginal() {
        ClipboardEntry<String> entry = new ClipboardEntry<>(
                1L, -2L, 3L, 3, 2, 4,
                List.of(
                        new ClipboardEntry.ClipboardBlock<>(0, 0, 1, "east"),
                        new ClipboardEntry.ClipboardBlock<>(2, 1, 3, "west")
                ),
                new Selection.Point(0, 64, 0)
        );
        var flipX = (java.util.function.UnaryOperator<String>) s -> "east".equals(s) ? "west" : "east";

        assertEquals(entry, entry.flipped(SelectionDirection.Axis.X, flipX).flipped(SelectionDirection.Axis.X, flipX));
        assertEquals(entry, entry.flipped(SelectionDirection.Axis.Y, s -> s).flipped(SelectionDirection.Axis.Y, s -> s));
        assertEquals(entry, entry.flipped(SelectionDirection.Axis.Z, s -> s).flipped(SelectionDirection.Axis.Z, s -> s));
    }

    @Test
    void cutCopiesAndClearsInSingleUndoableStepAndPasteOptionsIgnoreAirAndUseOriginalOrigin() {
        Map<Selection.Point, String> blocks = new HashMap<>();
        BlockAccess<String> world = new BlockAccess<>() {
            @Override public boolean isAccessible(Selection.Point p) { return true; }
            @Override public String getState(Selection.Point p) { return blocks.getOrDefault(p, AIR); }
            @Override public boolean isSupportedSource(Selection.Point p, String s) { return true; }
            @Override public boolean setState(Selection.Point p, String s) { blocks.put(p, s); return true; }
        };

        Selection.Point p0 = new Selection.Point(5, 64, 5);
        Selection.Point p1 = new Selection.Point(6, 64, 5);
        blocks.put(p0, STONE);
        blocks.put(p1, AIR);

        EditClipboard<String> clipboard = new EditClipboard<>();
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();
        Selection.Point copyOrigin = new Selection.Point(5, 64, 8);

        // Cut clears p0 to AIR and saves clipboard with copyOrigin
        EditResult<String> cutRes = RegionEditor.cut(
                new Selection(p0, p1), copyOrigin, AIR, world, clipboard, history, player, OVERWORLD, 4096);
        assertEquals(EditResult.Status.SUCCESS, cutRes.status());
        assertEquals(1, cutRes.changedCount());
        assertEquals(AIR, world.getState(p0));
        assertEquals(1, history.undoCount(player, OVERWORLD));

        // Paste with -a (ignoreAir) onto a target containing GLASS at second slot preserves GLASS
        Selection.Point targetFeet = new Selection.Point(20, 64, 8); // maps to (20,64,5)..(21,64,5)
        blocks.put(new Selection.Point(21, 64, 5), GLASS);
        EditResult<String> pasteNoAir = RegionEditor.paste(
                targetFeet, new PasteOptions(true, false), AIR::equals,
                world, clipboard, history, player, OVERWORLD, 4096);
        assertEquals(EditResult.Status.SUCCESS, pasteNoAir.status());
        assertEquals(STONE, world.getState(new Selection.Point(20, 64, 5)));
        assertEquals(GLASS, world.getState(new Selection.Point(21, 64, 5)));

        // Paste with -o (atCopyOrigin) restores back at (5,64,5) regardless of player's standing position
        EditResult<String> pasteOrigin = RegionEditor.paste(
                new Selection.Point(999, 64, 999), new PasteOptions(false, true), AIR::equals,
                world, clipboard, history, player, OVERWORLD, 4096);
        assertEquals(EditResult.Status.SUCCESS, pasteOrigin.status());
        assertEquals(STONE, world.getState(p0));

        // Clipboard without copyOrigin rejects -o
        ClipboardEntry<String> noOriginEntry = new ClipboardEntry<>(
                0, 0, 0, 1, 1, 1, List.of(new ClipboardEntry.ClipboardBlock<>(0, 0, 0, STONE)));
        clipboard.set(player, noOriginEntry);
        EditResult<String> missingOrigin = RegionEditor.paste(
                targetFeet, new PasteOptions(false, true), AIR::equals,
                world, clipboard, history, player, OVERWORLD, 4096);
        assertEquals(EditResult.Status.NO_COPY_ORIGIN, missingOrigin.status());
    }
}
