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

class RegionReplaceTest {
    private static final String OVERWORLD = "minecraft:overworld";

    private static final String AIR = "minecraft:air";
    private static final String STONE = "minecraft:stone";
    private static final String GLASS = "minecraft:glass";
    private static final String DIRT = "minecraft:dirt";
    private static final String CHEST = "minecraft:chest";

    @Test
    void mixedRegionReplacesOnlyExactMatchesAndPreservesChestAndOtherBlocks() {
        TestWorld world = new TestWorld(AIR);
        Selection selection = new Selection(new Selection.Point(0, 0, 0), new Selection.Point(2, 0, 1)); // 6 blocks
        Selection.Point stone1 = new Selection.Point(0, 0, 0);
        Selection.Point stone2 = new Selection.Point(2, 0, 1);
        Selection.Point chest = new Selection.Point(1, 0, 0);
        Selection.Point dirt = new Selection.Point(2, 0, 0);
        Selection.Point glass = new Selection.Point(0, 0, 1);
        Selection.Point air = new Selection.Point(1, 0, 1);

        world.putRaw(stone1, STONE);
        world.putRaw(stone2, STONE);
        world.putRaw(chest, CHEST);
        world.blockEntities.add(chest);
        world.putRaw(dirt, DIRT);
        world.putRaw(glass, GLASS);
        world.putRaw(air, AIR);

        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        EditResult<String> result = RegionEditor.replace(selection, STONE, GLASS, world, history, player, OVERWORLD);

        assertEquals(EditResult.Status.SUCCESS, result.status());
        assertEquals(2, result.changedCount());
        assertEquals(6L, result.selectionVolume());
        assertEquals(GLASS, world.rawState(stone1));
        assertEquals(GLASS, world.rawState(stone2));
        assertEquals(CHEST, world.rawState(chest));
        assertEquals(DIRT, world.rawState(dirt));
        assertEquals(GLASS, world.rawState(glass));
        assertEquals(AIR, world.rawState(air));
        assertEquals(2, world.writeCount());

        // Undo restores only the 2 replaced blocks and ignores the untouched chest/dirt
        EditResult<String> undo = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, undo.status());
        assertEquals(2, undo.changedCount());
        assertEquals(STONE, world.rawState(stone1));
        assertEquals(STONE, world.rawState(stone2));
        assertEquals(CHEST, world.rawState(chest));
        assertEquals(DIRT, world.rawState(dirt));
        assertEquals(GLASS, world.rawState(glass));
        assertEquals(AIR, world.rawState(air));
    }

    @Test
    void undoPreservesLaterPlayerChangesToUnmatchedCells() {
        TestWorld world = new TestWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();
        Selection.Point first = new Selection.Point(-4, 70, 3);
        Selection.Point other = new Selection.Point(-3, 70, 3);
        world.putRaw(first, STONE);
        world.putRaw(other, GLASS);

        assertEquals(1, RegionEditor.replace(new Selection(other, first), STONE, GLASS,
                world, history, player, OVERWORLD).changedCount());
        world.putRaw(other, DIRT);
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.undo(world, history, player, OVERWORLD).status());
        assertEquals(STONE, world.rawState(first));
        assertEquals(DIRT, world.rawState(other));
    }

    @Test
    void matchedBlockWithBlockEntityRejectsEntireOperationWithZeroWrites() {
        TestWorld world = new TestWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        // Seed prior history
        Selection prior = new Selection(new Selection.Point(10, 0, 0), new Selection.Point(10, 0, 0));
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.fill(prior, STONE, world, history, player, OVERWORLD).status());
        world.clearWriteLog();

        Selection.Point cleanStone = new Selection.Point(0, 0, 0);
        Selection.Point entityStone = new Selection.Point(1, 0, 0);
        world.putRaw(cleanStone, STONE);
        world.putRaw(entityStone, STONE);
        world.blockEntities.add(entityStone);

        Selection selection = new Selection(cleanStone, entityStone);
        EditResult<String> result = RegionEditor.replace(selection, STONE, GLASS, world, history, player, OVERWORLD);

        assertEquals(EditResult.Status.UNSUPPORTED_SOURCE, result.status());
        assertEquals(entityStone, result.failedPoint());
        assertEquals(0, world.writeCount());
        assertEquals(STONE, world.rawState(cleanStone));

        // Prior history preserved
        EditResult<String> undo = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, undo.status());
        assertEquals(AIR, world.rawState(new Selection.Point(10, 0, 0)));
    }

    @Test
    void unloadedChunkRejectsEvenWhenNoBlocksMatch() {
        TestWorld world = new TestWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection.Point unloaded = new Selection.Point(2, 0, 0);
        world.markInaccessible(unloaded);
        Selection selection = new Selection(new Selection.Point(0, 0, 0), unloaded);

        EditResult<String> result = RegionEditor.replace(selection, STONE, GLASS, world, history, player, OVERWORLD);

        assertEquals(EditResult.Status.INACCESSIBLE, result.status());
        assertEquals(unloaded, result.failedPoint());
        assertFalse(world.wasRead(unloaded));
        assertEquals(0, world.writeCount());
    }

    @Test
    void noMatchAndSameStateNoOpAreDistinguishedAndPreserveOldHistory() {
        TestWorld world = new TestWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        // Seed history with a fill
        Selection.Point p0 = new Selection.Point(0, 0, 0);
        Selection.Point p1 = new Selection.Point(1, 0, 0);
        Selection area = new Selection(p0, p1);
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.fill(area, STONE, world, history, player, OVERWORLD).status());
        world.clearWriteLog();

        // Case 1: no matching glass in stone-filled area -> NO_MATCH
        EditResult<String> noMatch = RegionEditor.replace(area, GLASS, STONE, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.NO_MATCH, noMatch.status());
        assertEquals(0, noMatch.changedCount());
        assertEquals(2L, noMatch.selectionVolume());
        assertEquals(0, world.writeCount());

        // Case 2: same-state replace (stone -> stone) with matching blocks -> NO_OP
        EditResult<String> sameState = RegionEditor.replace(area, STONE, STONE, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.NO_OP, sameState.status());
        assertEquals(0, sameState.changedCount());
        assertEquals(2L, sameState.selectionVolume());
        assertEquals(0, world.writeCount());

        // Old history from fill must still be intact
        EditResult<String> undo = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, undo.status());
        assertEquals(2, undo.changedCount());
        assertEquals(AIR, world.rawState(p0));
        assertEquals(AIR, world.rawState(p1));
    }

    @Test
    void setAndReplaceShareMultiStepUndoHistory() {
        TestWorld world = new TestWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection.Point p0 = new Selection.Point(0, 0, 0);
        Selection.Point p1 = new Selection.Point(1, 0, 0);
        Selection area = new Selection(p0, p1);

        // First: set -> stone
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.fill(area, STONE, world, history, player, OVERWORLD).status());

        // Second: replace stone -> glass (pushed onto shared undo stack)
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.replace(area, STONE, GLASS, world, history, player, OVERWORLD).status());

        // First undo reverts the replace (glass -> stone)
        EditResult<String> undo1 = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, undo1.status());
        assertEquals(STONE, world.rawState(p0));
        assertEquals(STONE, world.rawState(p1));

        // Second undo reverts the earlier set (stone -> air)
        EditResult<String> undo2 = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, undo2.status());
        assertEquals(AIR, world.rawState(p0));
        assertEquals(AIR, world.rawState(p1));

        // History is now empty
        assertEquals(EditResult.Status.NO_HISTORY,
                RegionEditor.undo(world, history, player, OVERWORLD).status());
    }

    @Test
    void writeFailureAfterWriteRollsBackAndPreservesPriorHistory() {
        TestWorld world = new TestWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        // Seed prior history at (10, 0, 0)
        Selection prior = new Selection(new Selection.Point(10, 0, 0), new Selection.Point(10, 0, 0));
        assertEquals(EditResult.Status.SUCCESS,
                RegionEditor.fill(prior, GLASS, world, history, player, OVERWORLD).status());

        Selection.Point first = new Selection.Point(0, 0, 0);
        Selection.Point middle = new Selection.Point(1, 0, 0);
        Selection.Point last = new Selection.Point(2, 0, 0);
        world.putRaw(first, STONE);
        world.putRaw(middle, CHEST);
        world.putRaw(last, STONE);
        world.failAfterWrite.put(last, true);

        EditResult<String> result = RegionEditor.replace(
                new Selection(first, last), STONE, GLASS, world, history, player, OVERWORLD);

        assertEquals(EditResult.Status.WRITE_FAILED_ROLLED_BACK, result.status());
        assertEquals(last, result.failedPoint());
        assertEquals(STONE, world.rawState(first));
        assertEquals(CHEST, world.rawState(middle));
        assertEquals(STONE, world.rawState(last));

        // Prior history is still intact
        EditResult<String> undo = RegionEditor.undo(world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.SUCCESS, undo.status());
        assertEquals(AIR, world.rawState(new Selection.Point(10, 0, 0)));
    }

    @Test
    void volumeLimitAndIncompleteSelectionRejectEvenWithNoMatches() {
        TestWorld world = new TestWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection incomplete = Selection.empty().withFirst(new Selection.Point(0, 0, 0));
        EditResult<String> incResult = RegionEditor.replace(incomplete, STONE, GLASS, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.INCOMPLETE_SELECTION, incResult.status());
        assertEquals(0, world.readCount());

        Selection tooLarge = new Selection(new Selection.Point(0, 0, 0), new Selection.Point(4096, 0, 0));
        EditResult<String> volResult = RegionEditor.replace(tooLarge, STONE, GLASS, world, history, player, OVERWORLD);
        assertEquals(EditResult.Status.VOLUME_EXCEEDED, volResult.status());
        assertEquals(4097L, volResult.selectionVolume());
        assertEquals(0, world.readCount());
    }

    @Test
    void fillStillRejectsNonWhitelistedSources() {
        TestWorld world = new TestWorld(AIR);
        EditHistory<String> history = new EditHistory<>();
        UUID player = UUID.randomUUID();

        Selection.Point chest = new Selection.Point(0, 0, 0);
        world.putRaw(chest, CHEST);
        EditResult<String> result = RegionEditor.fill(
                new Selection(chest, chest), STONE, world, history, player, OVERWORLD);

        assertEquals(EditResult.Status.UNSUPPORTED_SOURCE, result.status());
        assertEquals(0, world.writeCount());
    }

    @Test
    void onlyShortNamesAndExplicitMinecraftIdsAreAccepted() {
        for (SupportedBlock block : SupportedBlock.values()) {
            assertEquals(block, SupportedBlock.parse(block.shortName()).orElseThrow());
            assertEquals(block, SupportedBlock.parse(block.fullId()).orElseThrow());
            assertTrue(SupportedBlock.parse(":" + block.shortName()).isEmpty());
            assertTrue(SupportedBlock.parse("other:" + block.shortName()).isEmpty());
        }
    }

    @Test
    void langFilesContainAllReplaceKeys() throws Exception {
        List<String> requiredKeys = List.of(
                "command.almaedit.edit.lan_published",
                "command.almaedit.replace.unsupported_source_block",
                "command.almaedit.replace.unsupported_target_block",
                "command.almaedit.replace.unsupported_source",
                "command.almaedit.replace.no_match",
                "command.almaedit.replace.no_op",
                "command.almaedit.replace.success"
        );
        for (String path : List.of("/assets/almaedit/lang/en_us.json", "/assets/almaedit/lang/zh_cn.json")) {
            try (var in = RegionReplaceTest.class.getResourceAsStream(path)) {
                assertNotNull(in, "Missing lang file: " + path);
                String json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                for (String key : requiredKeys) {
                    assertTrue(json.contains("\"" + key + "\""), "Missing key " + key + " in " + path);
                }
            }
        }
    }

    private static final class TestWorld implements BlockAccess<String> {
        private static final Set<String> SUPPORTED_SOURCES = Set.of(AIR, STONE, GLASS);

        private final String defaultState;
        private final Map<Selection.Point, String> blocks = new HashMap<>();
        private final Set<Selection.Point> inaccessible = new HashSet<>();
        private final Set<Selection.Point> blockEntities = new HashSet<>();
        private final Map<Selection.Point, Boolean> failAfterWrite = new HashMap<>();
        private final Map<Selection.Point, Integer> writeAttemptsPerPoint = new HashMap<>();
        private final Set<Selection.Point> readPoints = new HashSet<>();
        private final List<Selection.Point> writeLog = new ArrayList<>();
        private int readCount = 0;

        TestWorld(String defaultState) {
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

        int writeCount() {
            return writeLog.size();
        }

        int readCount() {
            return readCount;
        }

        boolean wasRead(Selection.Point point) {
            return readPoints.contains(point);
        }

        void clearWriteLog() {
            writeLog.clear();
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
            blocks.put(point, state);
            if (attempt == 1 && failAfterWrite.containsKey(point)) {
                if (failAfterWrite.get(point)) {
                    throw new IllegalStateException("Simulated failure after writing " + point);
                }
                return false;
            }
            return true;
        }
    }
}
