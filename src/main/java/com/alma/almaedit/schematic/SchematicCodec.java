package com.alma.almaedit.schematic;

import com.alma.almaedit.edit.BlockSnapshot;
import com.alma.almaedit.edit.ClipboardEntry;
import com.alma.almaedit.selection.Selection;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Encodes and decodes {@link ClipboardEntry} snapshots to/from Minecraft compressed NBT tags.
 * Supports schema version 1 (blocks only) and version 2 (blocks + optional block entities).
 */
public final class SchematicCodec {
    public static final int FORMAT_VERSION = 2;

    public record DecodeResult(ClipboardEntry<BlockSnapshot> entry, String errorKey, Object... errorArgs) {
        public boolean isSuccess() {
            return entry != null;
        }

        public static DecodeResult ok(ClipboardEntry<BlockSnapshot> entry) {
            return new DecodeResult(entry, null);
        }

        public static DecodeResult error(String errorKey, Object... args) {
            return new DecodeResult(null, errorKey, args);
        }
    }

    private SchematicCodec() {
    }

    public static CompoundTag encode(ClipboardEntry<BlockSnapshot> entry) {
        Objects.requireNonNull(entry, "entry");
        CompoundTag root = new CompoundTag();
        root.putInt("version", FORMAT_VERSION);
        root.putInt("size_x", entry.sizeX());
        root.putInt("size_y", entry.sizeY());
        root.putInt("size_z", entry.sizeZ());
        root.putLong("offset_x", entry.offsetX());
        root.putLong("offset_y", entry.offsetY());
        root.putLong("offset_z", entry.offsetZ());
        if (entry.copyOrigin() != null) {
            root.putBoolean("has_origin", true);
            root.putInt("origin_x", entry.copyOrigin().x());
            root.putInt("origin_y", entry.copyOrigin().y());
            root.putInt("origin_z", entry.copyOrigin().z());
        }

        Map<BlockState, Integer> paletteIndex = new LinkedHashMap<>();
        ListTag paletteTag = new ListTag();
        int[] indices = new int[entry.blocks().size()];
        int[] coords = new int[entry.blocks().size() * 3];
        ListTag blockEntities = new ListTag();

        for (int i = 0; i < entry.blocks().size(); i++) {
            ClipboardEntry.ClipboardBlock<BlockSnapshot> block = entry.blocks().get(i);
            BlockSnapshot snap = block.state();
            Integer idx = paletteIndex.get(snap.state());
            if (idx == null) {
                idx = paletteTag.size();
                paletteIndex.put(snap.state(), idx);
                paletteTag.add(NbtUtils.writeBlockState(snap.state()));
            }
            indices[i] = idx;
            coords[i * 3] = block.dx();
            coords[i * 3 + 1] = block.dy();
            coords[i * 3 + 2] = block.dz();

            if (snap.hasBlockEntityNbt()) {
                CompoundTag beEntry = new CompoundTag();
                beEntry.putInt("index", i);
                beEntry.put("nbt", snap.copyBlockEntityNbt());
                blockEntities.add(beEntry);
            }
        }

        root.put("palette", paletteTag);
        root.put("indices", new IntArrayTag(indices));
        root.put("coords", new IntArrayTag(coords));
        if (!blockEntities.isEmpty()) {
            root.put("block_entities", blockEntities);
        }
        return root;
    }

    public static DecodeResult decode(CompoundTag root, long maxVolume, boolean allowBlockEntities) {
        if (root == null) {
            return DecodeResult.error("command.almaedit.schem.corrupt");
        }
        int version = root.getInt("version");
        if (version < 1 || version > FORMAT_VERSION) {
            return DecodeResult.error("command.almaedit.schem.unsupported_version", version);
        }
        int sizeX = root.getInt("size_x");
        int sizeY = root.getInt("size_y");
        int sizeZ = root.getInt("size_z");
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            return DecodeResult.error("command.almaedit.schem.corrupt");
        }
        long volume;
        try {
            volume = Math.multiplyExact(Math.multiplyExact((long) sizeX, (long) sizeY), (long) sizeZ);
        } catch (ArithmeticException overflow) {
            return DecodeResult.error("command.almaedit.set.volume_overflow", maxVolume);
        }
        if (volume > maxVolume) {
            return DecodeResult.error("command.almaedit.set.volume_exceeded", volume, maxVolume);
        }

        long offsetX = root.getLong("offset_x");
        long offsetY = root.getLong("offset_y");
        long offsetZ = root.getLong("offset_z");
        Selection.Point copyOrigin = root.getBoolean("has_origin")
                ? new Selection.Point(root.getInt("origin_x"), root.getInt("origin_y"), root.getInt("origin_z"))
                : null;

        ListTag paletteTag = root.getList("palette", Tag.TAG_COMPOUND);
        if (paletteTag.isEmpty()) {
            return DecodeResult.error("command.almaedit.schem.corrupt");
        }
        List<BlockState> palette = new ArrayList<>(paletteTag.size());
        for (int i = 0; i < paletteTag.size(); i++) {
            CompoundTag stateTag = paletteTag.getCompound(i);
            String blockName = stateTag.getString("Name");
            ResourceLocation loc = ResourceLocation.tryParse(blockName);
            if (loc == null || !BuiltInRegistries.BLOCK.containsKey(loc)) {
                return DecodeResult.error("command.almaedit.schem.unknown_block", blockName);
            }
            BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), stateTag);
            if (!allowBlockEntities && state.hasBlockEntity()) {
                return DecodeResult.error("command.almaedit.schem.block_entities_disabled", blockName);
            }
            palette.add(state);
        }

        int[] indices = root.getIntArray("indices");
        int[] coords = root.getIntArray("coords");
        if (indices.length == 0 || coords.length != indices.length * 3 || indices.length > volume) {
            return DecodeResult.error("command.almaedit.schem.corrupt");
        }

        Map<Integer, CompoundTag> beByIndex = new HashMap<>();
        if (root.contains("block_entities", Tag.TAG_LIST)) {
            ListTag beList = root.getList("block_entities", Tag.TAG_COMPOUND);
            if (!beList.isEmpty() && !allowBlockEntities) {
                return DecodeResult.error("command.almaedit.schem.block_entities_disabled", "block_entity");
            }
            for (int i = 0; i < beList.size(); i++) {
                CompoundTag beEntry = beList.getCompound(i);
                int idx = beEntry.getInt("index");
                if (idx < 0 || idx >= indices.length) {
                    return DecodeResult.error("command.almaedit.schem.corrupt");
                }
                beByIndex.put(idx, beEntry.getCompound("nbt"));
            }
        }

        List<ClipboardEntry.ClipboardBlock<BlockSnapshot>> blocks = new ArrayList<>(indices.length);
        for (int i = 0; i < indices.length; i++) {
            int pIdx = indices[i];
            if (pIdx < 0 || pIdx >= palette.size()) {
                return DecodeResult.error("command.almaedit.schem.corrupt");
            }
            int dx = coords[i * 3];
            int dy = coords[i * 3 + 1];
            int dz = coords[i * 3 + 2];
            if (dx < 0 || dx >= sizeX || dy < 0 || dy >= sizeY || dz < 0 || dz >= sizeZ) {
                return DecodeResult.error("command.almaedit.schem.corrupt");
            }
            BlockState state = palette.get(pIdx);
            CompoundTag nbt = beByIndex.get(i);
            blocks.add(new ClipboardEntry.ClipboardBlock<>(dx, dy, dz, BlockSnapshot.of(state, nbt)));
        }

        ClipboardEntry<BlockSnapshot> entry = new ClipboardEntry<>(
                offsetX, offsetY, offsetZ, sizeX, sizeY, sizeZ, blocks, copyOrigin
        );
        return DecodeResult.ok(entry);
    }
}
