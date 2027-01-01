package com.alma.almaedit.edit;

import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionBounds;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RegionClipboardTest {
    private static final String AIR = "minecraft:air";
    private static final String STONE = "minecraft:stone";
    private static final String GLASS = "minecraft:glass";
    private static final String DIRT = "minecraft:dirt";
    private static final String OVERWORLD = "minecraft:overworld";

    @Test
    void copyAndPastePreservesRelativeLayoutAndSupportsUndoRedo() {
        MemoryWorld world = new MemoryWorld(AIR);
        EditClipboard<String> clipboard = new EditClipboard<>();
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        // Build an asymmetric 2x2x1 pattern at (10, 64, 5)..(11, 65, 5)
        Selection.Point a = new Selection.Point(10, 64, 5);
        Selection.Point b = new Selection.Point(11, 64, 5);
        Selection.Point c = new Selection.Point(10, 65, 5);
        Selection.Point d = new Selection.Point(11, 65, 5);
        world.putRaw(a, STONE);
        world.putRaw(b, GLASS);
        world.putRaw(c, AIR);
        world.putRaw(d, STONE);

        Selection selection = new Selection(d, a); // reversed corners
        Selection.Point copyOrigin = new Selection.Point(10, 64, 8); // offset = (0, 0, -3)

        EditResult<String> copyResult = RegionEditor.copy(selection, copyOrigin, world, clipboard, player);
        assertEquals(EditResult.Status.SUCCESS, copyResult.status());
        assertEquals(4, copyResult.changedCount());
        assertEquals(4L, copyResult.selectionVolume());
        assertEquals(0, history.undoCount(player, OVERWORLD));

        // Verify target preview bounds at new player standing position (20, 64, 8) -> [20,22) x [64,66) x [5,6)
        Selection.Point pasteOrigin = new Selection.Point(20, 64, 8);
        ClipboardEntry<String> entry = clipboard.get(player).orElseThrow();
        assertEquals(new SelectionBounds(20L, 64L, 5L, 22L, 66L, 6L), entry.targetBoundsAt(pasteOrigin));

        // Paste at (20, 64, 8) -> target region (20, 64, 5)..(21, 65, 5)
        EditResult<String> pasteResult = RegionEditor.paste(pasteOrigin, world, clipboard, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, pasteResult.status());
        assertEquals(3, pasteResult.changedCount()); // 1 air cell unchanged
        assertEquals(4L, pasteResult.selectionVolume());

        // Target matches source layout
        assertEquals(STONE, world.rawState(new Selection.Point(20, 64, 5)));
        assertEquals(GLASS, world.rawState(new Selection.Point(21, 64, 5)));
        assertEquals(AIR, world.rawState(new Selection.Point(20, 65, 5)));
        assertEquals(STONE, world.rawState(new Selection.Point(21, 65, 5)));

        // Source untouched
        assertEquals(STONE, world.rawState(a));
        assertEquals(GLASS, world.rawState(b));
        assertEquals(AIR, world.rawState(c));
        assertEquals(STONE, world.rawState(d));

        // Pasting again at same spot is NO_OP and does not push duplicate history
        EditResult<String> repeat = RegionEditor.paste(pasteOrigin, world, clipboard, history, player, OVERWORLD);
        assertEquals(EditResult.Status.NO_OP, repeat.status());
        assertEquals(1, history.undoCount(player, OVERWORLD));

        // Undo restores target to air while leaving original structure untouched
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.undo(world, history, player, OVERWORLD).status());
        assertEquals(AIR, world.rawState(new Selection.Point(20, 64, 5)));
        assertEquals(AIR, world.rawState(new Selection.Point(21, 64, 5)));
        assertEquals(AIR, world.rawState(new Selection.Point(21, 65, 5)));
        assertEquals(STONE, world.rawState(a));
        assertEquals(GLASS, world.rawState(b));

        // Redo re-applies pasted structure
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.redo(world, history, player, OVERWORLD).status());
        assertEquals(STONE, world.rawState(new Selection.Point(20, 64, 5)));
        assertEquals(GLASS, world.rawState(new Selection.Point(21, 64, 5)));
        assertEquals(STONE, world.rawState(new Selection.Point(21, 65, 5)));
    }

    @Test
    void failedCopyPreservesExistingClipboardAndRedoStack() {
        MemoryWorld world = new MemoryWorld(AIR);
        EditClipboard<String> clipboard = new EditClipboard<>();
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection.Point okPoint = new Selection.Point(0, 64, 0);
        world.putRaw(okPoint, STONE);
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.copy(new Selection(okPoint, okPoint), okPoint, world, clipboard, player).status());

        // Seed undo + redo stack to confirm copy never clears redo
        Selection.Point editPoint = new Selection.Point(5, 64, 0);
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.fill(new Selection(editPoint, editPoint), GLASS, world, history, player, OVERWORLD).status());
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.undo(world, history, player, OVERWORLD).status());
        assertEquals(1, history.redoCount(player, OVERWORLD));

        // Copy with unsupported source (DIRT) is rejected and keeps old clipboard
        Selection.Point dirtPoint = new Selection.Point(2, 64, 0);
        world.putRaw(dirtPoint, DIRT);
        EditResult<String> badSource = RegionEditor.copy(new Selection(dirtPoint, dirtPoint), dirtPoint, world, clipboard, player);
        assertEquals(EditResult.Status.UNSUPPORTED_SOURCE, badSource.status());
        assertEquals(dirtPoint, badSource.failedPoint());
        assertEquals(STONE, clipboard.get(player).orElseThrow().blocks().getFirst().state());
        assertEquals(1, history.redoCount(player, OVERWORLD));

        // Copy exceeding 4096 blocks is rejected and keeps old clipboard
        Selection tooLarge = new Selection(new Selection.Point(0, 0, 0), new Selection.Point(16, 16, 16));
        EditResult<String> tooBig = RegionEditor.copy(tooLarge, okPoint, world, clipboard, player);
        assertEquals(EditResult.Status.VOLUME_EXCEEDED, tooBig.status());
        assertEquals(STONE, clipboard.get(player).orElseThrow().blocks().getFirst().state());
    }

    @Test
    void pasteRejectsEmptyClipboardUnsupportedTargetInaccessibleAndRollsBackOnWriteFailure() {
        MemoryWorld world = new MemoryWorld(AIR);
        EditClipboard<String> clipboard = new EditClipboard<>();
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        // Empty clipboard
        assertEquals(EditResult.Status.NO_CLIPBOARD,
                RegionEditor.paste(new Selection.Point(0, 64, 0), world, clipboard, history, player, OVERWORLD).status());

        // Copy 2-block stone bar at (0,64,0)..(1,64,0) from origin (0,64,0)
        Selection.Point s0 = new Selection.Point(0, 64, 0);
        Selection.Point s1 = new Selection.Point(1, 64, 0);
        world.putRaw(s0, STONE);
        world.putRaw(s1, STONE);
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.copy(new Selection(s0, s1), s0, world, clipboard, player).status());

        // Target has unsupported block / block entity at second slot -> zero writes
        Selection.Point t0 = new Selection.Point(10, 64, 0);
        Selection.Point t1 = new Selection.Point(11, 64, 0);
        world.putRaw(t1, DIRT);
        world.resetWrites();
        EditResult<String> unsupported = RegionEditor.paste(t0, world, clipboard, history, player, OVERWORLD);
        assertEquals(EditResult.Status.UNSUPPORTED_SOURCE, unsupported.status());
        assertEquals(t1, unsupported.failedPoint());
        assertEquals(0, world.writeCount());
        assertEquals(0, history.undoCount(player, OVERWORLD));

        // Target has inaccessible block -> zero writes
        world.putRaw(t1, AIR);
        world.markInaccessible(t1);
        EditResult<String> inaccessible = RegionEditor.paste(t0, world, clipboard, history, player, OVERWORLD);
        assertEquals(EditResult.Status.INACCESSIBLE, inaccessible.status());
        assertEquals(t1, inaccessible.failedPoint());
        assertEquals(0, world.writeCount());

        // Target write failure on second block rolls back first block and preserves history
        world.unmarkInaccessible(t1);
        world.failWriteAt(t1);
        EditResult<String> writeFailed = RegionEditor.paste(t0, world, clipboard, history, player, OVERWORLD);
        assertEquals(EditResult.Status.WRITE_FAILED_ROLLED_BACK, writeFailed.status());
        assertEquals(t1, writeFailed.failedPoint());
        assertEquals(AIR, world.rawState(t0));
        assertEquals(AIR, world.rawState(t1));
        assertEquals(0, history.undoCount(player, OVERWORLD));
    }

    @Test
    void clipboardBoundsDoNotOverflowAtMaxIntAndClearOnLogout() {
        MemoryWorld world = new MemoryWorld(AIR);
        EditClipboard<String> clipboard = new EditClipboard<>();
        UUID player = UUID.randomUUID();

        Selection.Point p = new Selection.Point(0, 64, 0);
        world.putRaw(p, STONE);
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.copy(new Selection(p, p), p, world, clipboard, player).status());

        ClipboardEntry<String> entry = clipboard.get(player).orElseThrow();
        SelectionBounds extreme = entry.targetBoundsAt(new Selection.Point(Integer.MAX_VALUE, 64, 0));
        assertEquals(Integer.MAX_VALUE, extreme.minX());
        assertEquals(2_147_483_648L, extreme.maxX());

        clipboard.removePlayer(player);
        assertTrue(clipboard.get(player).isEmpty());
    }

    private static final class MemoryWorld implements BlockAccess<String> {
        private final String defaultState;
        private final Map<Selection.Point, String> blocks = new HashMap<>();
        private final Set<Selection.Point> inaccessible = new HashSet<>();
        private Selection.Point failWritePoint;
        private int writes;

        MemoryWorld(String defaultState) {
            this.defaultState = defaultState;
        }

        void putRaw(Selection.Point point, String state) {
            blocks.put(point, state);
        }

        String rawState(Selection.Point point) {
            return blocks.getOrDefault(point, defaultState);
        }

        void markInaccessible(Selection.Point point) {
            inaccessible.add(point);
        }

        void unmarkInaccessible(Selection.Point point) {
            inaccessible.remove(point);
        }

        void failWriteAt(Selection.Point point) {
            this.failWritePoint = point;
        }

        void resetWrites() {
            this.writes = 0;
        }

        int writeCount() {
            return writes;
        }

        @Override
        public boolean isAccessible(Selection.Point point) {
            return !inaccessible.contains(point);
        }

        @Override
        public String getState(Selection.Point point) {
            return rawState(point);
        }

        @Override
        public boolean isSupportedSource(Selection.Point point, String state) {
            return AIR.equals(state) || STONE.equals(state) || GLASS.equals(state);
        }

        @Override
        public boolean setState(Selection.Point point, String state) {
            writes++;
            if (point.equals(failWritePoint)) {
                return false;
            }
            blocks.put(point, state);
            return true;
        }
    }
}
