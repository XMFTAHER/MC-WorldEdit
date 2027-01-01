package com.alma.almaedit.edit;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.Objects;

/**
 * Immutable snapshot of a Minecraft {@link BlockState} paired with optional position-independent
 * {@link CompoundTag} block-entity NBT (with {@code x}, {@code y}, {@code z} stripped).
 */
public final class BlockSnapshot {
    private final BlockState state;
    private final CompoundTag blockEntityNbt;

    private BlockSnapshot(BlockState state, CompoundTag normalizedNbt) {
        this.state = Objects.requireNonNull(state, "state");
        this.blockEntityNbt = normalizedNbt;
    }

    public static BlockSnapshot of(BlockState state) {
        return new BlockSnapshot(state, null);
    }

    public static BlockSnapshot of(BlockState state, CompoundTag blockEntityNbt) {
        if (blockEntityNbt == null) {
            return new BlockSnapshot(state, null);
        }
        CompoundTag copy = blockEntityNbt.copy();
        copy.remove("x");
        copy.remove("y");
        copy.remove("z");
        return new BlockSnapshot(state, copy);
    }

    public BlockState state() {
        return state;
    }

    public boolean hasBlockEntityNbt() {
        return blockEntityNbt != null;
    }

    public CompoundTag copyBlockEntityNbt() {
        return blockEntityNbt == null ? null : blockEntityNbt.copy();
    }

    public boolean isAir() {
        return state.isAir();
    }

    public BlockSnapshot rotate(Rotation rotation) {
        Objects.requireNonNull(rotation, "rotation");
        BlockState rotated = state.rotate(rotation);
        return new BlockSnapshot(rotated, blockEntityNbt);
    }

    public BlockSnapshot mirror(Mirror mirror) {
        Objects.requireNonNull(mirror, "mirror");
        BlockState mirrored = state.mirror(mirror);
        return new BlockSnapshot(mirrored, blockEntityNbt);
    }

    public BlockSnapshot flipVertical() {
        BlockState flipped = state;
        if (flipped.hasProperty(BlockStateProperties.HALF)) {
            Half half = flipped.getValue(BlockStateProperties.HALF);
            flipped = flipped.setValue(BlockStateProperties.HALF, half == Half.TOP ? Half.BOTTOM : Half.TOP);
        }
        if (flipped.hasProperty(BlockStateProperties.SLAB_TYPE)) {
            SlabType type = flipped.getValue(BlockStateProperties.SLAB_TYPE);
            if (type == SlabType.TOP) {
                flipped = flipped.setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM);
            } else if (type == SlabType.BOTTOM) {
                flipped = flipped.setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP);
            }
        }
        if (flipped.hasProperty(BlockStateProperties.FACING)) {
            Direction dir = flipped.getValue(BlockStateProperties.FACING);
            if (dir == Direction.UP) {
                flipped = flipped.setValue(BlockStateProperties.FACING, Direction.DOWN);
            } else if (dir == Direction.DOWN) {
                flipped = flipped.setValue(BlockStateProperties.FACING, Direction.UP);
            }
        }
        return new BlockSnapshot(flipped, blockEntityNbt);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof BlockSnapshot other)) {
            return false;
        }
        return Objects.equals(state, other.state) && Objects.equals(blockEntityNbt, other.blockEntityNbt);
    }

    @Override
    public int hashCode() {
        return Objects.hash(state, blockEntityNbt);
    }

    @Override
    public String toString() {
        return blockEntityNbt == null ? state.toString() : state + "+nbt";
    }
}
