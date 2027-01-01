package com.alma.almaedit.schematic;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SchematicNameAndStorageTest {

    @Test
    void validatorAcceptsSafeNamesAndRejectsTraversalAndInvalidChars() {
        assertTrue(SchematicNameValidator.isValid("house_01"));
        assertTrue(SchematicNameValidator.isValid("castle-tower"));
        assertTrue(SchematicNameValidator.isValid("a"));
        assertTrue(SchematicNameValidator.isValid("a".repeat(64)));

        assertFalse(SchematicNameValidator.isValid(null));
        assertFalse(SchematicNameValidator.isValid(""));
        assertFalse(SchematicNameValidator.isValid("a".repeat(65)));
        assertFalse(SchematicNameValidator.isValid("../secret"));
        assertFalse(SchematicNameValidator.isValid("..\\secret"));
        assertFalse(SchematicNameValidator.isValid("sub/house"));
        assertFalse(SchematicNameValidator.isValid("House"));
        assertFalse(SchematicNameValidator.isValid("my house"));
        assertFalse(SchematicNameValidator.isValid("house.nbt"));
    }

    @Test
    void storageResolvesListsAndDeletesSafelyWithinDirectory(@TempDir Path tempDir) throws Exception {
        SchematicStorage storage = new SchematicStorage(tempDir);
        assertTrue(storage.list().isEmpty());

        Path resolved = storage.resolveSafePath("bridge_v1");
        assertTrue(resolved.startsWith(storage.schematicsDir()));
        assertEquals("bridge_v1.nbt", resolved.getFileName().toString());

        Files.createDirectories(storage.schematicsDir());
        Files.writeString(storage.resolveSafePath("beta_house"), "dummy");
        Files.writeString(storage.resolveSafePath("alpha_tower"), "dummy");
        Files.writeString(storage.schematicsDir().resolve("INVALID.nbt"), "ignored");
        Files.writeString(storage.schematicsDir().resolve("readme.txt"), "ignored");

        assertEquals(List.of("alpha_tower", "beta_house"), storage.list());
        assertTrue(storage.delete("alpha_tower"));
        assertFalse(storage.delete("alpha_tower"));
        assertEquals(List.of("beta_house"), storage.list());

        assertThrows(IllegalArgumentException.class, () -> storage.resolveSafePath("../escape"));
        assertThrows(IllegalArgumentException.class, () -> storage.resolveSafePath("bad/name"));
    }
}
