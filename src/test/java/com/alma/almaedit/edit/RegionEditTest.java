package com.alma.almaedit.edit;

import com.alma.almaedit.selection.Selection;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RegionEditTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    private static final String AIR = "minecraft:air";
    private static final String STONE = "minecraft:stone";
    private static final String GLASS = "minecraft:glass";
    private static final String DIRT = "minecraft:dirt";
    private static final String CHEST = "minecraft:chest";

    @Test
    void eighteenBlockMixedRoundTripSkipsUnchangedAndConsumesHistory() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        // 3 x 2 x 3 = 18 blocks: x in [10..12], y in [64..65], z in [-5..-3]
        Selection selection = new Selection(new Selection.Point(12, 65, -3), new Selection.Point(10, 64, -5));
        Selection.Point preStone1 = new Selection.Point(10, 64, -5);
        Selection.Point preStone2 = new Selection.Point(11, 65, -4);
        Selection.Point preGlass1 = new Selection.Point(12, 64, -3);
        Selection.Point preGlass2 = new Selection.Point(10, 65, -3);
        world.putRaw(preStone1, STONE);
        world.putRaw(preStone2, STONE);
        world.putRaw(preGlass1, GLASS);
        world.putRaw(preGlass2, GLASS);

        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        EditResult<String> fillResult = RegionEditor.fill(selection, STONE, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, fillResult.status());
        assertEquals(16, fillResult.changedCount());
        assertEquals(18L, fillResult.selectionVolume());

        // Every cell in the 18-block region is now stone
        for (int x = 10; x <= 12; x++) {
            for (int y = 64; y <= 65; y++) {
                for (int z = -5; z <= -3; z++) {
                    assertEquals(STONE, world.rawState(new Selection.Point(x, y, z)));
                }
            }
        }

        // Changing an originally-stone cell (unchanged during fill) must NOT block undo
        world.putRaw(preStone1, DIRT);

        EditResult<String> undoResult = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, undoResult.status());
        assertEquals(16, undoResult.changedCount());

        // Verify original states restored; untouched preStone1 remains DIRT
        assertEquals(DIRT, world.rawState(preStone1));
        assertEquals(STONE, world.rawState(preStone2));
        assertEquals(GLASS, world.rawState(preGlass1));
        assertEquals(GLASS, world.rawState(preGlass2));
        assertEquals(AIR, world.rawState(new Selection.Point(11, 64, -5)));

        // History is consumed after successful undo
        EditResult<String> secondUndo = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.NO_HISTORY, secondUndo.status());
    }

    @Test
    void exactVolumeLimit4096SucceedsAnd4097FailsWithZeroWrites() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        // Exactly 16 x 16 x 16 = 4096
        Selection exact = new Selection(new Selection.Point(0, 0, 0), new Selection.Point(15, 15, 15));
        EditResult<String> ok = RegionEditor.fill(exact, GLASS, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, ok.status());
        assertEquals(4096, ok.changedCount());

        // 4097 x 1 x 1 = 4097 -> must fail with zero writes even if all cells already match target
        InMemoryWorld stoneWorld = new InMemoryWorld(STONE);
        Selection tooLarge = new Selection(new Selection.Point(0, 0, 0), new Selection.Point(4096, 0, 0));
        EditResult<String> rejected = RegionEditor.fill(tooLarge, STONE, stoneWorld, history, player, OVERWORLD);
        assertEquals(EditResult.Status.VOLUME_EXCEEDED, rejected.status());
        assertEquals(4097L, rejected.selectionVolume());
        assertEquals(0, stoneWorld.writeCount());
        assertEquals(0, stoneWorld.readCount());
    }

    @Test
    void volumeOverflowAndMaxIntSingleBlockAreHandledSafely() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection overflow = new Selection(
                new Selection.Point(Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE),
                new Selection.Point(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE));
        EditResult<String> overflowResult = RegionEditor.fill(overflow, STONE, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.VOLUME_EXCEEDED, overflowResult.status());
        assertTrue(overflowResult.volumeOverflow());
        assertEquals(0, world.writeCount());
        assertEquals(0, world.readCount());

        // Single block at Integer.MAX_VALUE must not infinite-loop
        Selection.Point maxPoint = new Selection.Point(Integer.MAX_VALUE, 0, Integer.MAX_VALUE);
        Selection singleMax = new Selection(maxPoint, maxPoint);
        EditResult<String> maxResult = RegionEditor.fill(singleMax, STONE, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, maxResult.status());
        assertEquals(1, maxResult.changedCount());
        assertEquals(STONE, world.rawState(maxPoint));
    }

    @Test
    void unsupportedSourceAtVeryLastBlockPerformsZeroWritesAndPreservesHistory() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        // Seed valid history first
        Selection firstEdit = new Selection(new Selection.Point(0, 0, 0), new Selection.Point(0, 0, 0));
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.fill(firstEdit, STONE, world, history, player, OVERWORLD).status());
        int writesBefore = world.writeCount();

        // 2x2x2 box where the very last coordinate (3, 3, 3) is DIRT (unsupported)
        Selection.Point lastPoint = new Selection.Point(3, 3, 3);
        world.putRaw(lastPoint, DIRT);
        Selection secondEdit = new Selection(new Selection.Point(2, 2, 2), lastPoint);

        EditResult<String> result = RegionEditor.fill(secondEdit, GLASS, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.UNSUPPORTED_SOURCE, result.status());
        assertEquals(lastPoint, result.failedPoint());
        assertEquals(writesBefore, world.writeCount());
        assertEquals(AIR, world.rawState(new Selection.Point(2, 2, 2)));

        // Also reject block entity / chest
        world.putRaw(lastPoint, CHEST);
        EditResult<String> chestResult = RegionEditor.fill(secondEdit, GLASS, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.UNSUPPORTED_SOURCE, chestResult.status());
        assertEquals(writesBefore, world.writeCount());

        // Previous history is still intact and undoable
        EditResult<String> undo = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, undo.status());
        assertEquals(AIR, world.rawState(new Selection.Point(0, 0, 0)));
    }

    @Test
    void unloadedOrInaccessibleLastBlockIsNeverReadAndPerformsZeroWrites() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection.Point lastPoint = new Selection.Point(3, 3, 3);
        world.markInaccessible(lastPoint);
        Selection selection = new Selection(new Selection.Point(2, 2, 2), lastPoint);

        EditResult<String> result = RegionEditor.fill(selection, STONE, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.INACCESSIBLE, result.status());
        assertEquals(lastPoint, result.failedPoint());
        assertEquals(0, world.writeCount());
        assertFalse(world.wasRead(lastPoint), "Inaccessible/unloaded block must never be read");
    }

    @Test
    void noOpFillDoesNotOverwritePreviousHistory() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection area = new Selection(new Selection.Point(0, 0, 0), new Selection.Point(1, 0, 0));
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.fill(area, STONE, world, history, player, OVERWORLD).status());

        // Second fill with same state -> NO_OP
        EditResult<String> noOp = RegionEditor.fill(area, STONE, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.NO_OP, noOp.status());
        assertEquals(0, noOp.changedCount());

        // Original history must still undo back to AIR
        EditResult<String> undo = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, undo.status());
        assertEquals(2, undo.changedCount());
        assertEquals(AIR, world.rawState(new Selection.Point(0, 0, 0)));
        assertEquals(AIR, world.rawState(new Selection.Point(1, 0, 0)));
    }

    @Test
    void partialWriteFailureRollsBackInReverseOrderAndPreservesHistory() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        // Seed prior history at (10, 0, 0)
        Selection prior = new Selection(new Selection.Point(10, 0, 0), new Selection.Point(10, 0, 0));
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.fill(prior, GLASS, world, history, player, OVERWORLD).status());

        // Prepare 4 blocks: (0,0,0)=AIR, (1,0,0)=GLASS, (2,0,0)=AIR, (3,0,0)=AIR
        world.putRaw(new Selection.Point(1, 0, 0), GLASS);
        Selection area = new Selection(new Selection.Point(0, 0, 0), new Selection.Point(3, 0, 0));
        world.failWriteAt(new Selection.Point(2, 0, 0));

        world.clearWriteLog();
        EditResult<String> result = RegionEditor.fill(area, STONE, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.WRITE_FAILED_ROLLED_BACK, result.status());
        assertEquals(new Selection.Point(2, 0, 0), result.failedPoint());

        // World must be completely restored to pre-edit states
        assertEquals(AIR, world.rawState(new Selection.Point(0, 0, 0)));
        assertEquals(GLASS, world.rawState(new Selection.Point(1, 0, 0)));
        assertEquals(AIR, world.rawState(new Selection.Point(2, 0, 0)));
        assertEquals(AIR, world.rawState(new Selection.Point(3, 0, 0)));

        // Verify reverse-order rollback: wrote (0,0,0), (1,0,0), failed (2,0,0), rolled back (1,0,0) then (0,0,0)
        List<Selection.Point> log = world.writeLog();
        assertEquals(List.of(
                new Selection.Point(0, 0, 0),
                new Selection.Point(1, 0, 0),
                new Selection.Point(2, 0, 0),
                new Selection.Point(1, 0, 0),
                new Selection.Point(0, 0, 0)
        ), log);

        // Prior history at (10,0,0) is still preserved
        world.clearFailWrites();
        EditResult<String> undo = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, undo.status());
        assertEquals(AIR, world.rawState(new Selection.Point(10, 0, 0)));
    }

    @Test
    void rollbackFailureIsExplicitlyReportedAndAttemptsRemainingRollbacks() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection area = new Selection(new Selection.Point(0, 0, 0), new Selection.Point(2, 0, 0));
        // Fail forward write at (2,0,0), and also fail rollback write at (1,0,0)
        world.failWriteAt(new Selection.Point(2, 0, 0));
        world.failSecondWriteAt(new Selection.Point(1, 0, 0));

        EditResult<String> result = RegionEditor.fill(area, STONE, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.WRITE_FAILED_ROLLBACK_INCOMPLETE, result.status());
        assertEquals(new Selection.Point(2, 0, 0), result.failedPoint());
        assertEquals(1, result.rollbackFailures());
        // (0,0,0) was still rolled back even though (1,0,0) failed rollback
        assertEquals(AIR, world.rawState(new Selection.Point(0, 0, 0)));
        assertEquals(STONE, world.rawState(new Selection.Point(1, 0, 0)));
    }

    @Test
    void undoConflictAtLastBlockRejectsEntireUndoWithZeroWritesAndPreservesHistory() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection area = new Selection(new Selection.Point(0, 0, 0), new Selection.Point(2, 0, 0));
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.fill(area, STONE, world, history, player, OVERWORLD).status());

        // Modify the last block after fill
        Selection.Point conflictPoint = new Selection.Point(2, 0, 0);
        world.putRaw(conflictPoint, GLASS);
        world.clearWriteLog();

        EditResult<String> undoConflict = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.CONFLICT, undoConflict.status());
        assertEquals(conflictPoint, undoConflict.failedPoint());
        assertEquals(1, undoConflict.conflictCount());
        assertTrue(world.writeLog().isEmpty(), "Conflicting undo must perform zero writes");
        assertEquals(STONE, world.rawState(new Selection.Point(0, 0, 0)));
        assertEquals(STONE, world.rawState(new Selection.Point(1, 0, 0)));

        // Fixing the conflict lets the preserved history succeed
        world.putRaw(conflictPoint, STONE);
        EditResult<String> undoOk = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, undoOk.status());
        assertEquals(3, undoOk.changedCount());
        assertEquals(AIR, world.rawState(new Selection.Point(0, 0, 0)));
        assertEquals(AIR, world.rawState(new Selection.Point(2, 0, 0)));
    }

    @Test
    void undoInaccessibleBlockDoesNotReadOrWriteAndPreservesHistory() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection area = new Selection(new Selection.Point(0, 0, 0), new Selection.Point(1, 0, 0));
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.fill(area, STONE, world, history, player, OVERWORLD).status());

        Selection.Point unloaded = new Selection.Point(1, 0, 0);
        world.markInaccessible(unloaded);
        world.clearReadLog();
        world.clearWriteLog();

        EditResult<String> undoResult = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.INACCESSIBLE, undoResult.status());
        assertEquals(unloaded, undoResult.failedPoint());
        assertFalse(world.wasRead(unloaded));
        assertTrue(world.writeLog().isEmpty());
        assertTrue(history.get(player, OVERWORLD).isPresent());
    }

    @Test
    void undoWriteFailureRollsBackAndPreservesHistory() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection area = new Selection(new Selection.Point(0, 0, 0), new Selection.Point(2, 0, 0));
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.fill(area, STONE, world, history, player, OVERWORLD).status());

        // Undo iterates in reverse: (2,0,0), (1,0,0), (0,0,0). Fail at (1,0,0).
        world.failWriteAt(new Selection.Point(1, 0, 0));
        EditResult<String> undoFail = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.WRITE_FAILED_ROLLED_BACK, undoFail.status());
        // (2,0,0) must have been rolled back to STONE
        assertEquals(STONE, world.rawState(new Selection.Point(2, 0, 0)));
        assertEquals(STONE, world.rawState(new Selection.Point(1, 0, 0)));
        assertEquals(STONE, world.rawState(new Selection.Point(0, 0, 0)));
        // History must still be present
        assertTrue(history.get(player, OVERWORLD).isPresent());
    }

    @Test
    void historyIsolatesPlayersDimensionsAndClearsOnLogoutAndStop() {
        EditHistory<String> history = new EditHistory<>();
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        EditHistoryEntry<String> entry = new EditHistoryEntry<>(
                List.of(new BlockChange<>(new Selection.Point(0, 0, 0), AIR, STONE)));

        history.set(alice, OVERWORLD, entry);
        history.set(alice, NETHER, entry);
        history.set(bob, OVERWORLD, entry);

        assertTrue(history.get(alice, OVERWORLD).isPresent());
        assertTrue(history.get(alice, NETHER).isPresent());
        assertTrue(history.get(bob, OVERWORLD).isPresent());
        assertTrue(history.get(bob, NETHER).isEmpty());

        history.removePlayer(alice);
        assertTrue(history.get(alice, OVERWORLD).isEmpty());
        assertTrue(history.get(alice, NETHER).isEmpty());
        assertTrue(history.get(bob, OVERWORLD).isPresent());

        history.clear();
        assertTrue(history.get(bob, OVERWORLD).isEmpty());
    }

    @Test
    void selectionSizeReportsMissingCornersCompleteAndOverflow() {
        SelectionSize empty = SelectionSize.of(Selection.empty());
        assertEquals(SelectionSize.Status.MISSING_BOTH, empty.status());

        SelectionSize onlyFirst = SelectionSize.of(Selection.empty().withFirst(new Selection.Point(1, 2, 3)));
        assertEquals(SelectionSize.Status.MISSING_SECOND, onlyFirst.status());

        SelectionSize onlySecond = SelectionSize.of(Selection.empty().withSecond(new Selection.Point(4, 5, 6)));
        assertEquals(SelectionSize.Status.MISSING_FIRST, onlySecond.status());

        SelectionSize complete = SelectionSize.of(
                new Selection(new Selection.Point(12, 65, -3), new Selection.Point(10, 64, -5)));
        assertEquals(SelectionSize.Status.COMPLETE, complete.status());
        assertEquals(3L, complete.sizeX());
        assertEquals(2L, complete.sizeY());
        assertEquals(3L, complete.sizeZ());
        assertEquals(18L, complete.volume());

        SelectionSize overflow = SelectionSize.of(new Selection(
                new Selection.Point(Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE),
                new Selection.Point(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE)));
        assertEquals(SelectionSize.Status.OVERFLOW, overflow.status());
    }

    @Test
    void supportedBlockParsesStoneAndGlassShortAndFullIdsOnly() {
        assertEquals(SupportedBlock.STONE, SupportedBlock.parse("stone").orElseThrow());
        assertEquals(SupportedBlock.STONE, SupportedBlock.parse("minecraft:stone").orElseThrow());
        assertEquals(SupportedBlock.GLASS, SupportedBlock.parse("glass").orElseThrow());
        assertEquals(SupportedBlock.GLASS, SupportedBlock.parse("minecraft:glass").orElseThrow());

        assertTrue(SupportedBlock.parse("air").isEmpty());
        assertTrue(SupportedBlock.parse("minecraft:air").isEmpty());
        assertTrue(SupportedBlock.parse("dirt").isEmpty());
        assertTrue(SupportedBlock.parse("minecraft:dirt").isEmpty());
        assertTrue(SupportedBlock.parse("").isEmpty());
        assertTrue(SupportedBlock.parse("STONE").isEmpty());
    }

    @Test
    void incompleteSelectionInFillPreservesHistoryWithZeroReadsOrWrites() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection prior = new Selection(new Selection.Point(0, 0, 0), new Selection.Point(0, 0, 0));
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.fill(prior, STONE, world, history, player, OVERWORLD).status());
        world.clearReadLog();
        world.clearWriteLog();

        EditResult<String> result = RegionEditor.fill(Selection.empty().withFirst(new Selection.Point(1, 1, 1)),
                GLASS, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.INCOMPLETE_SELECTION, result.status());
        assertEquals(0, world.readCount());
        assertEquals(0, world.writeCount());
        assertTrue(history.get(player, OVERWORLD).isPresent());
    }

    @Test
    void runtimeExceptionDuringWriteRollsBackCleanly() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection area = new Selection(new Selection.Point(0, 0, 0), new Selection.Point(2, 0, 0));
        world.throwOnWriteAt(new Selection.Point(2, 0, 0));

        EditResult<String> result = RegionEditor.fill(area, STONE, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.WRITE_FAILED_ROLLED_BACK, result.status());
        assertEquals(new Selection.Point(2, 0, 0), result.failedPoint());
        assertEquals(AIR, world.rawState(new Selection.Point(0, 0, 0)));
        assertEquals(AIR, world.rawState(new Selection.Point(1, 0, 0)));
        assertTrue(history.get(player, OVERWORLD).isEmpty());
    }

    @Test
    void undoReportsAllConflictsAndWritesNothing() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection area = new Selection(new Selection.Point(0, 0, 0), new Selection.Point(2, 0, 0));
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.fill(area, STONE, world, history, player, OVERWORLD).status());

        world.putRaw(new Selection.Point(0, 0, 0), GLASS);
        world.putRaw(new Selection.Point(2, 0, 0), AIR);
        world.clearWriteLog();

        EditResult<String> undo = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.CONFLICT, undo.status());
        assertEquals(new Selection.Point(0, 0, 0), undo.failedPoint());
        assertEquals(2, undo.conflictCount());
        assertTrue(world.writeLog().isEmpty());
        assertTrue(history.get(player, OVERWORLD).isPresent());
    }

    @Test
    void failedFillRestoresTheBlockThatChangedBeforeThrowing() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();
        Selection.Point first = new Selection.Point(0, 0, 0);
        Selection.Point last = new Selection.Point(1, 0, 0);
        world.failAfterWrite.put(last, true);

        var result = RegionEditor.fill(new Selection(first, last), STONE, world, history, player, OVERWORLD);

        assertEquals(EditResult.Status.WRITE_FAILED_ROLLED_BACK, result.status());
        assertEquals(AIR, world.rawState(first));
        assertEquals(AIR, world.rawState(last));
        assertTrue(history.get(player, OVERWORLD).isEmpty());
    }

    @Test
    void failedUndoRestoresTheBlockThatChangedBeforeReturningFalse() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();
        Selection.Point first = new Selection.Point(0, 0, 0);
        Selection.Point last = new Selection.Point(1, 0, 0);
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.fill(new Selection(first, last), STONE, world, history, player, OVERWORLD).status());
        world.failAfterWrite.put(first, false);
        world.lateFailureAttempt = 2;

        var result = RegionEditor.undo(world, history, player, OVERWORLD);

        assertEquals(EditResult.Status.WRITE_FAILED_ROLLED_BACK, result.status());
        assertEquals(STONE, world.rawState(first));
        assertEquals(STONE, world.rawState(last));
        assertTrue(history.get(player, OVERWORLD).isPresent());
    }

    @Test
    void rollbackChecksActualStateEvenIfRestoreReturnsFalse() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();
        Selection.Point first = new Selection.Point(0, 0, 0);
        Selection.Point last = new Selection.Point(1, 0, 0);
        world.failWrites.add(last);
        world.failAfterWrite.put(first, false);
        world.lateFailureAttempt = 2;

        var result = RegionEditor.fill(new Selection(first, last), GLASS, world, history, player, OVERWORLD);

        assertEquals(EditResult.Status.WRITE_FAILED_ROLLED_BACK, result.status());
        assertEquals(AIR, world.rawState(first));
    }

    @Test
    void undoRejectsBlockEntityEvenWhenStateMatchesAfter() {
        InMemoryWorld world = new InMemoryWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();
        Selection.Point first = new Selection.Point(0, 0, 0);
        Selection.Point last = new Selection.Point(1, 0, 0);
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.fill(new Selection(first, last), STONE, world, history, player, OVERWORLD).status());

        // State still equals the recorded `after`, but a (pending) block entity is indexed there.
        world.blockEntities.add(last);
        world.clearWriteLog();

        EditResult<String> undo = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.CONFLICT, undo.status());
        assertEquals(last, undo.failedPoint());
        assertEquals(1, undo.conflictCount());
        assertTrue(world.writeLog().isEmpty());
        assertEquals(STONE, world.rawState(first));
        assertTrue(history.get(player, OVERWORLD).isPresent());

        world.blockEntities.remove(last);
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.undo(world, history, player, OVERWORLD).status());
        assertEquals(AIR, world.rawState(last));
    }

    private static final class InMemoryWorld implements BlockAccess<String> {
        private static final Set<String> SUPPORTED_SOURCES = Set.of(AIR, STONE, GLASS);

        private final String defaultState;
        private final Map<Selection.Point, String> blocks = new HashMap<>();
        private final Set<Selection.Point> inaccessible = new HashSet<>();
        private final Set<Selection.Point> blockEntities = new HashSet<>();
        private final Set<Selection.Point> failWrites = new HashSet<>();
        private final Set<Selection.Point> throwWrites = new HashSet<>();
        private final Map<Selection.Point, Boolean> failAfterWrite = new HashMap<>();
        private int lateFailureAttempt = 1;
        private final Map<Selection.Point, Integer> failOnNthWrite = new HashMap<>();
        private final Map<Selection.Point, Integer> writeAttemptsPerPoint = new HashMap<>();
        private final Set<Selection.Point> readPoints = new HashSet<>();
        private final List<Selection.Point> writeLog = new ArrayList<>();
        private int readCount = 0;

        InMemoryWorld(String defaultState) {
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

        void failWriteAt(Selection.Point point) {
            failWrites.add(point);
        }

        void throwOnWriteAt(Selection.Point point) {
            throwWrites.add(point);
        }

        void clearFailWrites() {
            failWrites.clear();
            throwWrites.clear();
            failOnNthWrite.clear();
        }

        void failSecondWriteAt(Selection.Point point) {
            failOnNthWrite.put(point, 2);
        }

        int writeCount() {
            return writeLog.size();
        }

        int readCount() {
            return readCount;
        }

        boolean wasRead(Selection.Point point) {
            return readPoints.contains(point);
        }

        void clearReadLog() {
            readPoints.clear();
            readCount = 0;
        }

        void clearWriteLog() {
            writeLog.clear();
        }

        List<Selection.Point> writeLog() {
            return List.copyOf(writeLog);
        }

        @Override
        public boolean isAccessible(Selection.Point point) {
            return !inaccessible.contains(point);
        }

        @Override
        public String getState(Selection.Point point) {
            readCount++;
            readPoints.add(point);
            if (inaccessible.contains(point)) {
                throw new AssertionError("Read attempted on inaccessible point: " + point);
            }
            return blocks.getOrDefault(point, defaultState);
        }

        @Override
        public boolean isSupportedSource(Selection.Point point, String state) {
            return SUPPORTED_SOURCES.contains(state) && !blockEntities.contains(point);
        }

        @Override
        public boolean setState(Selection.Point point, String state) {
            writeLog.add(point);
            int attempt = writeAttemptsPerPoint.merge(point, 1, Integer::sum);
            if (throwWrites.contains(point)) {
                throw new IllegalStateException("Simulated write exception at " + point);
            }
            if (failWrites.contains(point)) {
                return false;
            }
            Integer failAt = failOnNthWrite.get(point);
            if (failAt != null && failAt == attempt) {
                return false;
            }
            blocks.put(point, state);
            if (attempt == lateFailureAttempt && failAfterWrite.containsKey(point)) {
                if (failAfterWrite.get(point)) {
                    throw new IllegalStateException("Simulated failure after writing " + point);
                }
                return false;
            }
            return true;
        }
    }
}
