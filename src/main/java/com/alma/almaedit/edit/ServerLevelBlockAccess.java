package com.alma.almaedit.edit;

import com.alma.almaedit.selection.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class ServerLevelBlockAccess implements BlockAccess<BlockState> {
    public static final int EDIT_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static volatile List<String> cachedBlockSuggestions;

    public record ResolvedBlock(String fullId, BlockState state) {
    }

    private final ServerLevel level;

    public ServerLevelBlockAccess(ServerLevel level) {
        this.level = Objects.requireNonNull(level, "level");
    }

    public static BlockState toBlockState(SupportedBlock block) {
        Objects.requireNonNull(block, "block");
        return switch (block) {
            case STONE -> Blocks.STONE.defaultBlockState();
            case GLASS -> Blocks.GLASS.defaultBlockState();
        };
    }

    public static Optional<ResolvedBlock> resolveBlock(String raw) {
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
        if (defaultState.hasBlockEntity()) {
            return Optional.empty();
        }
        return Optional.of(new ResolvedBlock(fullId, defaultState));
    }

    public static List<String> supportedBlockSuggestions() {
        List<String> cached = cachedBlockSuggestions;
        if (cached != null) {
            return cached;
        }
        List<String> suggestions = new ArrayList<>();
        for (var entry : BuiltInRegistries.BLOCK.entrySet()) {
            Block block = entry.getValue();
            if (block.defaultBlockState().hasBlockEntity()) {
                continue;
            }
            ResourceLocation id = entry.getKey().location();
            suggestions.add(id.toString());
            if ("minecraft".equals(id.getNamespace())) {
                suggestions.add(id.getPath());
            }
        }
        List<String> immutable = List.copyOf(suggestions);
        cachedBlockSuggestions = immutable;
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
    public BlockState getState(Selection.Point point) {
        Objects.requireNonNull(point, "point");
        BlockPos pos = toBlockPos(point);
        LevelChunk chunk = getLoadedChunk(pos);
        if (chunk == null) {
            throw new IllegalStateException("Chunk is not loaded at " + point);
        }
        return chunk.getBlockState(pos);
    }

    @Override
    public boolean isSupportedSource(Selection.Point point, BlockState state) {
        Objects.requireNonNull(point, "point");
        if (state == null || state.hasBlockEntity()) {
            return false;
        }
        BlockPos pos = toBlockPos(point);
        LevelChunk chunk = getLoadedChunk(pos);
        // Index-only lookups: live map plus pending NBT (same coverage as getBlockEntitiesPos()
        // without copying). Never call getBlockEntity(...), which promotes pending entries.
        return chunk != null
                && !chunk.getBlockEntities().containsKey(pos)
                && chunk.getBlockEntityNbt(pos) == null;
    }

    @Override
    public boolean setState(Selection.Point point, BlockState state) {
        Objects.requireNonNull(point, "point");
        Objects.requireNonNull(state, "state");
        if (!isAccessible(point)) {
            return false;
        }
        return level.setBlock(toBlockPos(point), state, EDIT_FLAGS);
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
