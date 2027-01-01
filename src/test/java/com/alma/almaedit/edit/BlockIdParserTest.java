package com.alma.almaedit.edit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlockIdParserTest {

    @Test
    void normalizesShortNamesToMinecraftNamespace() {
        assertEquals("minecraft:air", BlockIdParser.normalize("air").orElseThrow());
        assertEquals("minecraft:stone", BlockIdParser.normalize("stone").orElseThrow());
        assertEquals("minecraft:oak_planks", BlockIdParser.normalize("oak_planks").orElseThrow());
        assertEquals("minecraft:stone_bricks", BlockIdParser.normalize("  stone_bricks  ").orElseThrow());
    }

    @Test
    void acceptsValidNamespacedIds() {
        assertEquals("minecraft:glass", BlockIdParser.normalize("minecraft:glass").orElseThrow());
        assertEquals("minecraft:oak_log", BlockIdParser.normalize("minecraft:oak_log").orElseThrow());
        assertEquals("custom_mod:marble.tile/v1-a", BlockIdParser.normalize("custom_mod:marble.tile/v1-a").orElseThrow());
    }

    @Test
    void rejectsEmptyNamespaceEmptyPathUppercaseAndInvalidChars() {
        assertTrue(BlockIdParser.normalize(null).isEmpty());
        assertTrue(BlockIdParser.normalize("").isEmpty());
        assertTrue(BlockIdParser.normalize("   ").isEmpty());
        assertTrue(BlockIdParser.normalize(":stone").isEmpty());
        assertTrue(BlockIdParser.normalize(":oak_planks").isEmpty());
        assertTrue(BlockIdParser.normalize("minecraft:").isEmpty());
        assertTrue(BlockIdParser.normalize(":").isEmpty());
        assertTrue(BlockIdParser.normalize("a:b:c").isEmpty());
        assertTrue(BlockIdParser.normalize("STONE").isEmpty());
        assertTrue(BlockIdParser.normalize("Minecraft:stone").isEmpty());
        assertTrue(BlockIdParser.normalize("oak planks").isEmpty());
        assertTrue(BlockIdParser.normalize("mod/bad:stone").isEmpty());
        assertTrue(BlockIdParser.normalize("minecraft:stone[axis=y]").isEmpty());
    }
}
