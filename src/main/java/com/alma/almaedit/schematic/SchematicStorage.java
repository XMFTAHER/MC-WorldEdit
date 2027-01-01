package com.alma.almaedit.schematic;

import com.alma.almaedit.edit.BlockSnapshot;
import com.alma.almaedit.edit.ClipboardEntry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Manages persisted schematics under {@code <baseDir>/almaedit/schematics/<name>.nbt}.
 */
public final class SchematicStorage {
    private static final long MAX_NBT_BYTES = 32L * 1024L * 1024L;
    private static final String EXTENSION = ".nbt";

    private final Path schematicsDir;

    public SchematicStorage(Path gameOrServerDir) {
        Objects.requireNonNull(gameOrServerDir, "gameOrServerDir");
        this.schematicsDir = gameOrServerDir.resolve("almaedit").resolve("schematics").toAbsolutePath().normalize();
    }

    public Path schematicsDir() {
        return schematicsDir;
    }

    public Path resolveSafePath(String name) {
        if (!SchematicNameValidator.isValid(name)) {
            throw new IllegalArgumentException("Invalid schematic name: " + name);
        }
        Path candidate = schematicsDir.resolve(name + EXTENSION).normalize();
        if (!candidate.startsWith(schematicsDir)) {
            throw new IllegalArgumentException("Schematic path escapes directory: " + name);
        }
        return candidate;
    }

    public void save(String name, ClipboardEntry<BlockSnapshot> entry) throws IOException {
        Path file = resolveSafePath(name);
        Files.createDirectories(schematicsDir);
        CompoundTag tag = SchematicCodec.encode(entry);
        NbtIo.writeCompressed(tag, file);
    }

    public SchematicCodec.DecodeResult load(String name, long maxVolume, boolean allowBlockEntities) throws IOException {
        Path file = resolveSafePath(name);
        if (!Files.isRegularFile(file)) {
            return SchematicCodec.DecodeResult.error("command.almaedit.schem.not_found", name);
        }
        CompoundTag tag;
        try {
            tag = NbtIo.readCompressed(file, NbtAccounter.create(MAX_NBT_BYTES));
        } catch (IOException | RuntimeException e) {
            return SchematicCodec.DecodeResult.error("command.almaedit.schem.corrupt");
        }
        return SchematicCodec.decode(tag, maxVolume, allowBlockEntities);
    }

    public boolean delete(String name) throws IOException {
        Path file = resolveSafePath(name);
        return Files.deleteIfExists(file);
    }

    public List<String> list() throws IOException {
        if (!Files.isDirectory(schematicsDir)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.list(schematicsDir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .filter(f -> f.endsWith(EXTENSION))
                    .map(f -> f.substring(0, f.length() - EXTENSION.length()))
                    .filter(SchematicNameValidator::isValid)
                    .sorted(Comparator.naturalOrder())
                    .toList();
        }
    }
}
