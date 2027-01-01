package com.alma.almaedit.async;

import com.alma.almaedit.edit.BlockAccess;
import com.alma.almaedit.edit.BlockChange;
import com.alma.almaedit.edit.EditHistory;
import com.alma.almaedit.edit.EditResult;
import com.alma.almaedit.edit.RegionEditor;
import com.alma.almaedit.geometry.SelectionShapeType;
import com.alma.almaedit.network.ClientEditState;
import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionBounds;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class AsyncQueueAndNetworkStateTest {
    private static final String AIR = "air";
    private static final String STONE = "stone";
    private static final String OVERWORLD = "minecraft:overworld";

    @Test
    void chunkedQueueAppliesAcrossTicksCommitsSingleHistoryAndSupportsCancelRollback() {
        Map<Selection.Point, String> blocks = new HashMap<>();
        BlockAccess<String> world = new BlockAccess<>() {
            @Override public boolean isAccessible(Selection.Point p) { return true; }
            @Override public String getState(Selection.Point p) { return blocks.getOrDefault(p, AIR); }
            @Override public boolean isSupportedSource(Selection.Point p, String s) { return true; }
            @Override public boolean setState(Selection.Point p, String s) { blocks.put(p, s); return true; }
        };
        EditHistory<String> history = new EditHistory<>();
        TickedEditQueue<String> queue = new TickedEditQueue<>();
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();

        List<BlockChange<String>> aliceChanges = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            aliceChanges.add(new BlockChange<>(new Selection.Point(i, 64, 0), AIR, STONE));
        }
        EditJob<String> aliceJob = new EditJob<>(alice, OVERWORLD, "//set stone", aliceChanges, 10L, world, history, true);
        assertTrue(queue.submit(aliceJob));
        // Duplicate concurrent job for same player is rejected
        assertFalse(queue.submit(aliceJob));

        // Bob runs concurrently on separate coordinates and cancels mid-way
        List<BlockChange<String>> bobChanges = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            bobChanges.add(new BlockChange<>(new Selection.Point(i, 70, 0), AIR, STONE));
        }
        EditJob<String> bobJob = new EditJob<>(bob, OVERWORLD, "//set stone", bobChanges, 10L, world, history, true);
        assertTrue(queue.submit(bobJob));

        // Tick 1 (budget 4): both advance to 4/10
        List<Integer> percents = new ArrayList<>();
        assertTrue(queue.tick(4, (job, prog) -> percents.add(prog.percent())).isEmpty());
        assertEquals(2, percents.size());
        assertEquals(40, percents.get(0));
        assertEquals(STONE, world.getState(new Selection.Point(3, 70, 0)));
        assertEquals(AIR, world.getState(new Selection.Point(4, 70, 0)));

        // Bob cancels mid-job -> all 4 applied blocks rolled back, zero history recorded for Bob
        var cancelled = queue.cancel(bob).orElseThrow();
        assertTrue(cancelled.cancelled());
        assertEquals(4, cancelled.result().changedCount());
        assertEquals(0, history.undoCount(bob, OVERWORLD));
        for (int i = 0; i < 10; i++) {
            assertEquals(AIR, world.getState(new Selection.Point(i, 70, 0)));
        }

        // Tick 2 (4 -> 8) & Tick 3 (8 -> 10) complete Alice's job as ONE history entry
        assertTrue(queue.tick(4, null).isEmpty());
        var completions = queue.tick(4, null);
        assertEquals(1, completions.size());
        assertEquals(EditResult.Status.SUCCESS, completions.getFirst().result().status());
        assertEquals(10, completions.getFirst().result().changedCount());
        assertEquals(1, history.undoCount(alice, OVERWORLD));

        // Undo reverses all 10 blocks in one step
        assertEquals(EditResult.Status.SUCCESS, RegionEditor.undo(world, history, alice, OVERWORLD).status());
        for (int i = 0; i < 10; i++) {
            assertEquals(AIR, world.getState(new Selection.Point(i, 64, 0)));
        }
    }

    @Test
    void midJobWriteFailureRollsBackAcrossPreviousTicks() {
        Map<Selection.Point, String> blocks = new HashMap<>();
        Selection.Point failPt = new Selection.Point(6, 64, 0);
        BlockAccess<String> world = new BlockAccess<>() {
            @Override public boolean isAccessible(Selection.Point p) { return true; }
            @Override public String getState(Selection.Point p) { return blocks.getOrDefault(p, AIR); }
            @Override public boolean isSupportedSource(Selection.Point p, String s) { return true; }
            @Override public boolean setState(Selection.Point p, String s) {
                if (p.equals(failPt)) return false;
                blocks.put(p, s);
                return true;
            }
        };
        EditHistory<String> history = new EditHistory<>();
        TickedEditQueue<String> queue = new TickedEditQueue<>();
        UUID player = UUID.randomUUID();
        List<BlockChange<String>> changes = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            changes.add(new BlockChange<>(new Selection.Point(i, 64, 0), AIR, STONE));
        }
        queue.submit(new EditJob<>(player, OVERWORLD, "//set stone", changes, 10L, world, history, true));

        assertTrue(queue.tick(4, null).isEmpty()); // writes 0..3
        var completions = queue.tick(4, null); // fails at 6 -> rolls back 5..0
        assertEquals(1, completions.size());
        assertEquals(EditResult.Status.WRITE_FAILED_ROLLED_BACK, completions.getFirst().result().status());
        assertEquals(failPt, completions.getFirst().result().failedPoint());
        assertEquals(0, history.undoCount(player, OVERWORLD));
        for (int i = 0; i < 10; i++) {
            assertEquals(AIR, world.getState(new Selection.Point(i, 64, 0)));
        }
    }

    @Test
    void clientEditStateAppliesAndClearsNetworkSnapshotsCleanly() {
        ClientEditState.clear();
        Selection sel = new Selection(new Selection.Point(1, 64, 2), new Selection.Point(3, 66, 4));
        ClientEditState.applySelection(OVERWORLD, SelectionShapeType.SPHERE, sel, List.of(), 4, 2);
        ClientEditState.applyClipboardPreview(new ClientEditState.ClipboardPreview(1, 0, -2, 3, 4, 5));
        ClientEditState.applyOverlayState(true, false);

        assertEquals(OVERWORLD, ClientEditState.dimensionId());
        assertEquals(SelectionShapeType.SPHERE, ClientEditState.shapeType());
        assertEquals(sel, ClientEditState.selection());
        assertEquals(4, ClientEditState.undoCount());
        assertEquals(2, ClientEditState.redoCount());
        assertTrue(ClientEditState.overlayVisible());
        assertFalse(ClientEditState.depthTest());
        assertEquals(new SelectionBounds(11, 64, 8, 14, 68, 13),
                ClientEditState.clipboardPreview().targetBoundsAt(new Selection.Point(10, 64, 10)));

        ClientEditState.clear();
        assertNull(ClientEditState.clipboardPreview());
        assertFalse(ClientEditState.selection().isComplete());
        assertTrue(ClientEditState.depthTest());
    }

    @Test
    void enUsAndZhCnLangFilesHaveIdenticalKeySets() throws Exception {
        Set<String> enKeys = extractJsonKeys("/assets/almaedit/lang/en_us.json");
        Set<String> zhKeys = extractJsonKeys("/assets/almaedit/lang/zh_cn.json");
        assertEquals(enKeys, zhKeys, "en_us.json and zh_cn.json translation keys must match exactly");
        assertTrue(enKeys.size() >= 100, "Expected comprehensive M1-M8 translations");
    }

    private static Set<String> extractJsonKeys(String resourcePath) throws Exception {
        try (var in = AsyncQueueAndNetworkStateTest.class.getResourceAsStream(resourcePath)) {
            assertNotNull(in, "Missing lang resource: " + resourcePath);
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            Set<String> keys = new HashSet<>();
            Matcher matcher = Pattern.compile("^\\s*\"([^\"]+)\"\\s*:", Pattern.MULTILINE).matcher(json);
            while (matcher.find()) {
                assertTrue(keys.add(matcher.group(1)), "Duplicate key in " + resourcePath + ": " + matcher.group(1));
            }
            return keys;
        }
    }
}
