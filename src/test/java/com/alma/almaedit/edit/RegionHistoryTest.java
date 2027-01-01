package com.alma.almaedit.edit;

import com.alma.almaedit.selection.Selection;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RegionHistoryTest {
    private static final String AIR = "minecraft:air";
    private static final String STONE = "minecraft:stone";
    private static final String GLASS = "minecraft:glass";
    private static final String DIRT = "minecraft:dirt";
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    @Test
    void multiStepFillReplaceFillRoundTripUndoAndRedoThreeTimes() {
        MemoryWorld world = new MemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection.Point p0 = new Selection.Point(0, 64, 0);
        Selection.Point p1 = new Selection.Point(1, 64, 0);
        Selection.Point p2 = new Selection.Point(2, 64, 0);
        Selection full = new Selection(p0, p2);
        Selection left = new Selection(p0, p0);

        // Step 1: fill all 3 blocks with stone
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.fill(full, STONE, world, history, player, OVERWORLD).status());
        // Step 2: replace p0..p2 stone -> glass
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.replace(full, STONE, GLASS, world, history, player, OVERWORLD).status());
        // Step 3: fill p0 with stone
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.fill(left, STONE, world, history, player, OVERWORLD).status());

        assertEquals(3, history.undoCount(player, OVERWORLD));
        assertEquals(0, history.redoCount(player, OVERWORLD));

        // Undo 3: p0 stone -> glass
        EditResult<String> u1 = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, u1.status());
        assertEquals(1, u1.changedCount());
        assertEquals(GLASS, world.rawState(p0));
        assertEquals(GLASS, world.rawState(p1));
        assertEquals(GLASS, world.rawState(p2));

        // Undo 2: all glass -> stone
        EditResult<String> u2 = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, u2.status());
        assertEquals(3, u2.changedCount());
        assertEquals(STONE, world.rawState(p0));
        assertEquals(STONE, world.rawState(p1));
        assertEquals(STONE, world.rawState(p2));

        // Undo 1: all stone -> air
        EditResult<String> u3 = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, u3.status());
        assertEquals(3, u3.changedCount());
        assertEquals(AIR, world.rawState(p0));
        assertEquals(AIR, world.rawState(p1));
        assertEquals(AIR, world.rawState(p2));

        // Fourth undo has no history
        assertEquals(EditResult.Status.NO_HISTORY,
                RegionEditor.undo(world, history, player, OVERWORLD).status());
        assertEquals(0, history.undoCount(player, OVERWORLD));
        assertEquals(3, history.redoCount(player, OVERWORLD));

        // Redo 1: all air -> stone
        EditResult<String> r1 = RegionEditor.redo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, r1.status());
        assertEquals(3, r1.changedCount());
        assertEquals(STONE, world.rawState(p0));
        assertEquals(STONE, world.rawState(p1));
        assertEquals(STONE, world.rawState(p2));

        // Redo 2: all stone -> glass
        EditResult<String> r2 = RegionEditor.redo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, r2.status());
        assertEquals(3, r2.changedCount());
        assertEquals(GLASS, world.rawState(p0));
        assertEquals(GLASS, world.rawState(p1));
        assertEquals(GLASS, world.rawState(p2));

        // Redo 3: p0 glass -> stone
        EditResult<String> r3 = RegionEditor.redo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, r3.status());
        assertEquals(1, r3.changedCount());
        assertEquals(STONE, world.rawState(p0));
        assertEquals(GLASS, world.rawState(p1));
        assertEquals(GLASS, world.rawState(p2));

        // Fourth redo has no history
        assertEquals(EditResult.Status.NO_HISTORY,
                RegionEditor.redo(world, history, player, OVERWORLD).status());
        assertEquals(3, history.undoCount(player, OVERWORLD));
        assertEquals(0, history.redoCount(player, OVERWORLD));
    }

    @Test
    void historyEnforcesDefaultCapOfTenAndEvictsOldestEntries() {
        assertEquals(10, EditHistory.DEFAULT_MAX_HISTORY);

        MemoryWorld world = new MemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        // Perform 12 distinct single-block edits at x = 0..11
        for (int x = 0; x < 12; x++) {
            Selection.Point p = new Selection.Point(x, 64, 0);
            assertEquals(EditResult.Status.SUCCESS,
                    RegionEditor.fill(new Selection(p, p), STONE, world, history, player, OVERWORLD).status());
        }

        assertEquals(10, history.undoCount(player, OVERWORLD));

        // Only the 10 most recent edits (x = 11 down to 2) can be undone
        for (int x = 11; x >= 2; x--) {
            assertEquals(EditResult.Status.SUCCESS,
                    RegionEditor.undo(world, history, player, OVERWORLD).status());
            assertEquals(AIR, world.rawState(new Selection.Point(x, 64, 0)));
        }

        // 11th undo fails; oldest 2 edits (x = 0, 1) were evicted and remain STONE
        assertEquals(EditResult.Status.NO_HISTORY,
                RegionEditor.undo(world, history, player, OVERWORLD).status());
        assertEquals(STONE, world.rawState(new Selection.Point(0, 64, 0)));
        assertEquals(STONE, world.rawState(new Selection.Point(1, 64, 0)));

        // All 10 undone edits can be redone
        assertEquals(10, history.redoCount(player, OVERWORLD));
        for (int x = 2; x < 12; x++) {
            assertEquals(EditResult.Status.SUCCESS,
                    RegionEditor.redo(world, history, player, OVERWORLD).status());
            assertEquals(STONE, world.rawState(new Selection.Point(x, 64, 0)));
        }
        assertEquals(EditResult.Status.NO_HISTORY,
                RegionEditor.redo(world, history, player, OVERWORLD).status());
    }

    @Test
    void newEffectiveEditClearsRedoStackWhileFailedOrNoOpEditsPreserveIt() {
        MemoryWorld world = new MemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection.Point p0 = new Selection.Point(0, 64, 0);
        Selection.Point p1 = new Selection.Point(1, 64, 0);
        Selection s0 = new Selection(p0, p0);
        Selection s1 = new Selection(p1, p1);

        // Edit A (p0 -> stone), Edit B (p1 -> glass), then undo B
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.fill(s0, STONE, world, history, player, OVERWORLD).status());
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.fill(s1, GLASS, world, history, player, OVERWORLD).status());
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.undo(world, history, player, OVERWORLD).status());
        assertEquals(1, history.undoCount(player, OVERWORLD));
        assertEquals(1, history.redoCount(player, OVERWORLD));

        // No-op fill, no-match replace, and failed fill must preserve redo stack
        assertEquals(EditResult.Status.NO_OP, RegionEditor.fill(s0, STONE, world, history, player, OVERWORLD).status());
        assertEquals(EditResult.Status.NO_MATCH, RegionEditor.replace(s0, GLASS, STONE, world, history, player, OVERWORLD).status());
        world.putRaw(new Selection.Point(5, 64, 0), DIRT);
        Selection bad = new Selection(new Selection.Point(5, 64, 0), new Selection.Point(5, 64, 0));
        assertEquals(EditResult.Status.UNSUPPORTED_SOURCE, RegionEditor.fill(bad, STONE, world, history, player, OVERWORLD).status());
        assertEquals(1, history.redoCount(player, OVERWORLD));

        // New effective edit C on p0 (stone -> glass) clears redo stack
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.fill(s0, GLASS, world, history, player, OVERWORLD).status());
        assertEquals(0, history.redoCount(player, OVERWORLD));
        assertEquals(2, history.undoCount(player, OVERWORLD));
        assertEquals(EditResult.Status.NO_HISTORY, RegionEditor.redo(world, history, player, OVERWORLD).status());

        // Both C and A can still be undone in LIFO order
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.undo(world, history, player, OVERWORLD).status());
        assertEquals(STONE, world.rawState(p0));
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.undo(world, history, player, OVERWORLD).status());
        assertEquals(AIR, world.rawState(p0));
    }

    @Test
    void redoConflictRejectsEntireRedoWithZeroWritesAndPreservesRedoStack() {
        MemoryWorld world = new MemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection.Point p0 = new Selection.Point(0, 64, 0);
        Selection.Point p1 = new Selection.Point(1, 64, 0);
        Selection area = new Selection(p0, p1);

        assertEquals(EditResult.Status.SUCCESS, RegionEditor.fill(area, STONE, world, history, player, OVERWORLD).status());
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.undo(world, history, player, OVERWORLD).status());

        // Player manually places GLASS at p1 (expected AIR before redo)
        world.putRaw(p1, GLASS);
        world.resetWrites();

        EditResult<String> conflict = RegionEditor.redo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.CONFLICT, conflict.status());
        assertEquals(1, conflict.conflictCount());
        assertEquals(p1, conflict.failedPoint());
        assertEquals(0, world.writeCount());
        assertEquals(1, history.redoCount(player, OVERWORLD));

        // Block entity on matching before state must also trigger conflict
        world.putRaw(p1, AIR);
        world.markBlockEntity(p1);
        EditResult<String> entityConflict = RegionEditor.redo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.CONFLICT, entityConflict.status());
        assertEquals(0, world.writeCount());
        assertEquals(1, history.redoCount(player, OVERWORLD));

        // Clearing conflict allows redo to succeed
        world.unmarkBlockEntity(p1);
        EditResult<String> ok = RegionEditor.redo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, ok.status());
        assertEquals(STONE, world.rawState(p0));
        assertEquals(STONE, world.rawState(p1));
        assertEquals(0, history.redoCount(player, OVERWORLD));
        assertEquals(1, history.undoCount(player, OVERWORLD));
    }

    @Test
    void redoInaccessibleBlockAndWriteFailurePreserveRedoStackAndRollBack() {
        MemoryWorld world = new MemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection.Point p0 = new Selection.Point(0, 64, 0);
        Selection.Point p1 = new Selection.Point(1, 64, 0);
        Selection area = new Selection(p0, p1);

        assertEquals(EditResult.Status.SUCCESS, RegionEditor.fill(area, STONE, world, history, player, OVERWORLD).status());
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.undo(world, history, player, OVERWORLD).status());

        // Inaccessible block
        world.markInaccessible(p1);
        world.resetWrites();
        EditResult<String> inaccessible = RegionEditor.redo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.INACCESSIBLE, inaccessible.status());
        assertEquals(p1, inaccessible.failedPoint());
        assertEquals(0, world.writeCount());
        assertEquals(1, history.redoCount(player, OVERWORLD));

        // Write failure on second block rolls back first block to AIR and keeps redo entry
        world.unmarkInaccessible(p1);
        world.failWriteAt(p1);
        EditResult<String> rolledBack = RegionEditor.redo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.WRITE_FAILED_ROLLED_BACK, rolledBack.status());
        assertEquals(p1, rolledBack.failedPoint());
        assertEquals(AIR, world.rawState(p0));
        assertEquals(AIR, world.rawState(p1));
        assertEquals(1, history.redoCount(player, OVERWORLD));
        assertEquals(0, history.undoCount(player, OVERWORLD));
    }

    @Test
    void historyIsolatesDimensionsAndPlayersAndClearsOnLogoutOrClear() {
        MemoryWorld overworld = new MemoryWorld(AIR);
        MemoryWorld nether = new MemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();

        Selection.Point p = new Selection.Point(0, 64, 0);
        Selection area = new Selection(p, p);

        assertEquals(EditResult.Status.SUCCESS, RegionEditor.fill(area, STONE, overworld, history, playerA, OVERWORLD).status());
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.fill(area, GLASS, nether, history, playerA, NETHER).status());
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.undo(overworld, history, playerA, OVERWORLD).status());

        // Player A has redo in overworld, undo in nether; Player B has neither
        assertEquals(0, history.undoCount(playerA, OVERWORLD));
        assertEquals(1, history.redoCount(playerA, OVERWORLD));
        assertEquals(1, history.undoCount(playerA, NETHER));
        assertEquals(0, history.redoCount(playerA, NETHER));
        assertEquals(EditResult.Status.NO_HISTORY, RegionEditor.redo(overworld, history, playerB, OVERWORLD).status());
        assertEquals(EditResult.Status.NO_HISTORY, RegionEditor.undo(nether, history, playerB, NETHER).status());

        // removePlayer clears both undo and redo stacks for that player
        history.removePlayer(playerA);
        assertEquals(0, history.undoCount(playerA, NETHER));
        assertEquals(0, history.redoCount(playerA, OVERWORLD));
        assertEquals(EditResult.Status.NO_HISTORY, RegionEditor.redo(overworld, history, playerA, OVERWORLD).status());
        assertEquals(EditResult.Status.NO_HISTORY, RegionEditor.undo(nether, history, playerA, NETHER).status());
    }

    private static final class MemoryWorld implements BlockAccess<String> {
        private final String defaultState;
        private final Map<Selection.Point, String> blocks = new HashMap<>();
        private final Set<Selection.Point> inaccessible = new HashSet<>();
        private final Set<Selection.Point> blockEntities = new HashSet<>();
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

        void markBlockEntity(Selection.Point point) {
            blockEntities.add(point);
        }

        void unmarkBlockEntity(Selection.Point point) {
            blockEntities.remove(point);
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
            if (blockEntities.contains(point)) {
                return false;
            }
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
