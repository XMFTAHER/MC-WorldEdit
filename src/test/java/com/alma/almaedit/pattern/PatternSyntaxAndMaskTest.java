package com.alma.almaedit.pattern;

import com.alma.almaedit.edit.BlockAccess;
import com.alma.almaedit.edit.EditHistory;
import com.alma.almaedit.edit.EditResult;
import com.alma.almaedit.edit.RegionEditor;
import com.alma.almaedit.selection.Selection;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PatternSyntaxAndMaskTest {

    @Test
    void parsesBlockSpecsWithPropertiesAndRejectsMalformedSyntax() {
        var simple = PatternSyntax.parseBlockSpec("stone").orElseThrow();
        assertEquals("minecraft:stone", simple.fullId());
        assertFalse(simple.hasProperties());

        var stairs = PatternSyntax.parseBlockSpec("oak_stairs[facing=north,half=top]").orElseThrow();
        assertEquals("minecraft:oak_stairs", stairs.fullId());
        assertEquals("north", stairs.properties().get("facing"));
        assertEquals("top", stairs.properties().get("half"));

        assertTrue(PatternSyntax.parseBlockSpec("oak_stairs[]").isEmpty());
        assertTrue(PatternSyntax.parseBlockSpec("oak_stairs[facing=north,facing=south]").isEmpty());
        assertTrue(PatternSyntax.parseBlockSpec("oak_stairs[facing=north").isEmpty());
        assertTrue(PatternSyntax.parseBlockSpec(":stone").isEmpty());
        assertTrue(PatternSyntax.parseBlockSpec("STONE").isEmpty());
    }

    @Test
    void parsesWeightedPatternsWithCommasInsideBrackets() {
        var terms = PatternSyntax.parsePattern("70%oak_stairs[facing=north,half=top],30%cobblestone").orElseThrow();
        assertEquals(2, terms.size());
        assertEquals(70.0, terms.get(0).weight(), 1e-9);
        assertEquals("minecraft:oak_stairs", terms.get(0).blockSpec().fullId());
        assertEquals("top", terms.get(0).blockSpec().properties().get("half"));
        assertEquals(30.0, terms.get(1).weight(), 1e-9);
        assertEquals("minecraft:cobblestone", terms.get(1).blockSpec().fullId());

        assertTrue(PatternSyntax.parsePattern("0%stone").isEmpty());
        assertTrue(PatternSyntax.parsePattern("-10%stone").isEmpty());
        assertTrue(PatternSyntax.parsePattern("50%").isEmpty());
        assertTrue(PatternSyntax.parsePattern("%stone").isEmpty());
        assertTrue(PatternSyntax.parsePattern("stone,,dirt").isEmpty());
    }

    @Test
    void parsesTagsNegationsAndMultiTermMasks() {
        var terms = PatternSyntax.parseMask("#minecraft:planks,!oak_planks,oak_log[axis=x]").orElseThrow();
        assertEquals(3, terms.size());
        assertTrue(terms.get(0).isTag());
        assertFalse(terms.get(0).negated());
        assertEquals("minecraft:planks", terms.get(0).tagId());

        assertFalse(terms.get(1).isTag());
        assertTrue(terms.get(1).negated());
        assertEquals("minecraft:oak_planks", terms.get(1).blockSpec().fullId());

        assertFalse(terms.get(2).negated());
        assertEquals("x", terms.get(2).blockSpec().properties().get("axis"));

        assertTrue(PatternSyntax.parseMask("!!air").isEmpty());
        assertTrue(PatternSyntax.parseMask("#").isEmpty());
        assertTrue(PatternSyntax.parseMask("!").isEmpty());
    }

    @Test
    void weightedPatternProducesDeterministicDistributionAndCompositeMaskFiltersAccurately() {
        WeightedPattern<String> pattern = new WeightedPattern<>(List.of(
                new WeightedPattern.Entry<>(70.0, "stone"),
                new WeightedPattern.Entry<>(30.0, "cobble")
        ));
        Random rng = new Random(42L);
        int stoneCount = 0;
        for (int i = 0; i < 1000; i++) {
            if ("stone".equals(pattern.pick(new Selection.Point(i, 64, 0), rng))) {
                stoneCount++;
            }
        }
        assertTrue(stoneCount > 640 && stoneCount < 760, "Expected ~70% stone, got " + stoneCount);

        // Positive OR + Negative AND NOT
        BlockMask<String> onlyNeg = BlockMask.composite(List.of(), List.of(BlockMask.exact("air"), BlockMask.exact("bedrock")));
        assertFalse(onlyNeg.matches("air"));
        assertFalse(onlyNeg.matches("bedrock"));
        assertTrue(onlyNeg.matches("stone"));

        BlockMask<String> posAndNeg = BlockMask.composite(
                List.of(s -> s.endsWith("_planks")),
                List.of(BlockMask.exact("oak_planks"))
        );
        assertTrue(posAndNeg.matches("spruce_planks"));
        assertFalse(posAndNeg.matches("oak_planks"));
        assertFalse(posAndNeg.matches("stone"));

        // Integration with RegionEditor.replace
        Map<Selection.Point, String> blocks = new HashMap<>();
        blocks.put(new Selection.Point(0, 64, 0), "spruce_planks");
        blocks.put(new Selection.Point(1, 64, 0), "oak_planks");
        BlockAccess<String> world = new BlockAccess<>() {
            @Override public boolean isAccessible(Selection.Point p) { return true; }
            @Override public String getState(Selection.Point p) { return blocks.getOrDefault(p, "air"); }
            @Override public boolean isSupportedSource(Selection.Point p, String s) { return true; }
            @Override public boolean setState(Selection.Point p, String s) { blocks.put(p, s); return true; }
        };
        EditHistory<String> history = new EditHistory<>();
        EditResult<String> res = RegionEditor.replace(
                new Selection(new Selection.Point(0, 64, 0), new Selection.Point(1, 64, 0)),
                posAndNeg,
                BlockPattern.single("stone"),
                world, history, UUID.randomUUID(), "minecraft:overworld", new Random(1L), 4096);
        assertEquals(EditResult.Status.SUCCESS, res.status());
        assertEquals(1, res.changedCount());
        assertEquals("stone", blocks.get(new Selection.Point(0, 64, 0)));
        assertEquals("oak_planks", blocks.get(new Selection.Point(1, 64, 0)));
    }
}
