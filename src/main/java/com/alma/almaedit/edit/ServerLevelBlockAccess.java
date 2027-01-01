package com.alma.almaedit.edit;

import com.alma.almaedit.config.AlmaEditConfig;
import com.alma.almaedit.selection.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class ServerLevelBlockAccess implements BlockAccess<BlockSnapshot> {
    public static final int EDIT_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static volatile List<String> cachedNonEntitySuggestions;
    private static volatile List<String> cachedAllSuggestions;

    public record ResolvedBlock(String fullId, BlockState state) {
    }

    private final ServerLevel level;
    private final boolean allowBlockEntities;

    public ServerLevelBlockAccess(ServerLevel level) {
        this(level, AlmaEditConfig.allowBlockEntities());
    }

    public ServerLevelBlockAccess(ServerLevel level, boolean allowBlockEntities) {
        this.level = Objects.requireNonNull(level, "level");
        this.allowBlockEntities = allowBlockEntities;
    }

    public ServerLevel level() {
        return level;
    }

    public boolean allowBlockEntities() {
        return allowBlockEntities;
    }

    public static BlockState toBlockState(SupportedBlock block) {
        Objects.requireNonNull(block, "block");
        return switch (block) {
            case STONE -> Blocks.STONE.defaultBlockState();
            case GLASS -> Blocks.GLASS.defaultBlockState();
        };
    }

    public static Optional<ResolvedBlock> resolveBlock(String raw) {
        return resolveBlock(raw, AlmaEditConfig.allowBlockEntities());
    }

    public static Optional<ResolvedBlock> resolveBlock(String raw, boolean allowBlockEntities) {
        Optional<String> normalizedOpt = BlockIdParser.normalize(raw);
        if (normalizedOpt.isEmpty()) {
            return Optional.empty();
        }
        String fullId = normalizedOpt.get();
        ResourceLocation location = ResourceLocation.tryParse(fullId);
        if (location == null) {
            return Optional.empty();
        }
        Optional<Block> blockOpt = BuiltInRegistries.BLOCK.getOptional(location);
        if (blockOpt.isEmpty()) {
            return Optional.empty();
        }
        BlockState defaultState = blockOpt.get().defaultBlockState();
        if (!allowBlockEntities && defaultState.hasBlockEntity()) {
            return Optional.empty();
        }
        return Optional.of(new ResolvedBlock(fullId, defaultState));
    }

    public static List<String> supportedBlockSuggestions() {
        boolean allowEntities = AlmaEditConfig.allowBlockEntities();
        List<String> cached = allowEntities ? cachedAllSuggestions : cachedNonEntitySuggestions;
        if (cached != null) {
            return cached;
        }
        List<String> suggestions = new ArrayList<>();
        for (var entry : BuiltInRegistries.BLOCK.entrySet()) {
            Block block = entry.getValue();
            if (!allowEntities && block.defaultBlockState().hasBlockEntity()) {
                continue;
            }
            ResourceLocation id = entry.getKey().location();
            suggestions.add(id.toString());
            if ("minecraft".equals(id.getNamespace())) {
                suggestions.add(id.getPath());
            }
        }
        List<String> immutable = List.copyOf(suggestions);
        if (allowEntities) {
            cachedAllSuggestions = immutable;
        } else {
            cachedNonEntitySuggestions = immutable;
        }
        return immutable;
    }

    @Override
    public boolean isAccessible(Selection.Point point) {
        Objects.requireNonNull(point, "point");
        if (!level.getServer().isSameThread() || level.isDebug()) {
            return false;
        }
        BlockPos pos = toBlockPos(point);
        if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
            return false;
        }
        return getLoadedChunk(pos) != null;
    }

    @Override
    public BlockSnapshot getState(Selection.Point point) {
        Objects.requireNonNull(point, "point");
        BlockPos pos = toBlockPos(point);
        LevelChunk chunk = getLoadedChunk(pos);
        if (chunk == null) {
            throw new IllegalStateException("Chunk is not loaded at " + point);
        }
        BlockState state = chunk.getBlockState(pos);
        if (!allowBlockEntities) {
            return BlockSnapshot.of(state);
        }
        BlockEntity live = chunk.getBlockEntities().get(pos);
        if (live != null) {
            CompoundTag nbt = live.saveWithFullMetadata(level.registryAccess());
            return BlockSnapshot.of(state, nbt);
        }
        CompoundTag pending = chunk.getBlockEntityNbt(pos);
        if (pending != null) {
            return BlockSnapshot.of(state, pending);
        }
        return BlockSnapshot.of(state);
    }

    @Override
    public boolean isSupportedSource(Selection.Point point, BlockSnapshot snapshot) {
        Objects.requireNonNull(point, "point");
        if (snapshot == null || snapshot.state() == null) {
            return false;
        }
        BlockPos pos = toBlockPos(point);
        LevelChunk chunk = getLoadedChunk(pos);
        if (chunk == null) {
            return false;
        }
        if (allowBlockEntities) {
            return true;
        }
        if (snapshot.state().hasBlockEntity() || snapshot.hasBlockEntityNbt()) {
            return false;
        }
        // Index-only lookups: live map plus pending NBT without promoting pending entries.
        return !chunk.getBlockEntities().containsKey(pos)
                && chunk.getBlockEntityNbt(pos) == null;
    }

    @Override
    public boolean setState(Selection.Point point, BlockSnapshot snapshot) {
        Objects.requireNonNull(point, "point");
        Objects.requireNonNull(snapshot, "snapshot");
        if (!isAccessible(point)) {
            return false;
        }
        BlockPos pos = toBlockPos(point);
        LevelChunk chunk = getLoadedChunk(pos);
        if (chunk == null) {
            return false;
        }
        // Prevent container item drops / duplication when overwriting or undoing a block entity.
        BlockEntity existing = chunk.getBlockEntities().get(pos);
        if (existing != null) {
            Clearable.tryClear(existing);
            level.removeBlockEntity(pos);
        } else if (chunk.getBlockEntityNbt(pos) != null) {
            chunk.removeBlockEntity(pos);
        }

        boolean placed = level.setBlock(pos, snapshot.state(), EDIT_FLAGS);
        if (!placed) {
            return false;
        }

        if (snapshot.hasBlockEntityNbt()) {
            BlockEntity created = level.getBlockEntity(pos);
            if (created != null) {
                CompoundTag tag = snapshot.copyBlockEntityNbt();
                tag.putInt("x", pos.getX());
                tag.putInt("y", pos.getY());
                tag.putInt("z", pos.getZ());
                created.loadWithComponents(tag, level.registryAccess());
                created.setChanged();
                level.sendBlockUpdated(pos, snapshot.state(), snapshot.state(), Block.UPDATE_CLIENTS);
            }
        }
        return true;
    }

    private LevelChunk getLoadedChunk(BlockPos pos) {
        return level.getChunkSource().getChunkNow(
                SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ())
        );
    }

    private static BlockPos toBlockPos(Selection.Point point) {
        return new BlockPos(point.x(), point.y(), point.z());
    }
}
