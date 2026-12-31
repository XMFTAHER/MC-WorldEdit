package com.alma.almaedit;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import net.neoforged.fml.common.Mod;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AlmaEditModContractTest {
    private static String metadata;
    private static UnmodifiableConfig descriptor;
    private static UnmodifiableConfig mod;

    @BeforeAll
    static void readProcessedMetadata() throws IOException {
        try (var input = AlmaEditModContractTest.class.getResourceAsStream("/META-INF/neoforge.mods.toml")) {
            assertNotNull(input, "Missing processed mod descriptor");
            metadata = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        descriptor = new TomlParser().parse(metadata);
        List<UnmodifiableConfig> mods = descriptor.get("mods");
        assertEquals(1, mods.size());
        mod = mods.getFirst();
    }

    @Test
    void modIdIsAlmaedit() {
        assertEquals("almaedit", mod.get("modId"));
    }

    @Test
    void displayNameIsAlmaEdit() {
        assertEquals("AlmaEdit", mod.get("displayName"));
    }

    @Test
    void noPlaceholdersRemainUnexpanded() {
        assertFalse(metadata.contains("${"));
    }

    @Test
    void targetsOnlyMinecraftOneTwentyOneOne() {
        List<UnmodifiableConfig> dependencies = descriptor.get("dependencies.almaedit");
        var minecraft = dependencies.stream().filter(dep -> "minecraft".equals(dep.get("modId")))
                .findFirst().orElseThrow();
        assertEquals("required", minecraft.get("type"));
        assertEquals("[1.21.1]", minecraft.get("versionRange"));
    }

    @Test
    void entryPointModIdMatchesMetadataModId() {
        Mod annotation = AlmaEdit.class.getAnnotation(Mod.class);
        assertNotNull(annotation);
        assertEquals(annotation.value(), mod.get("modId"));
    }
}
