package com.alma.almaedit.selection;

import java.util.Objects;

public record Selection(Point first, Point second) {
    private static final Selection EMPTY = new Selection(null, null);

    public record Point(int x, int y, int z) {
    }

    public static Selection empty() {
        return EMPTY;
    }

    public Selection withFirst(Point first) {
        return new Selection(Objects.requireNonNull(first, "first"), this.second);
    }

    public Selection withSecond(Point second) {
        return new Selection(this.first, Objects.requireNonNull(second, "second"));
    }

    public boolean isComplete() {
        return first != null && second != null;
    }

    public SelectionBounds bounds() {
        return SelectionBounds.of(this);
    }

    public long sizeX() {
        requireComplete();
        return axisLength(first.x(), second.x());
    }

    public long sizeY() {
        requireComplete();
        return axisLength(first.y(), second.y());
    }

    public long sizeZ() {
        requireComplete();
        return axisLength(first.z(), second.z());
    }

    public long volume() {
        requireComplete();
        return Math.multiplyExact(Math.multiplyExact(sizeX(), sizeY()), sizeZ());
    }

    /**
     * Expands the face pointing in {@code direction} outward by {@code amount} blocks.
     * Negative amounts contract that face (clamped to a 1-block thickness).
     */
    public Selection expand(SelectionDirection direction, int amount) {
        Objects.requireNonNull(direction, "direction");
        requireComplete();
        long minX = Math.min((long) first.x(), (long) second.x());
        long maxX = Math.max((long) first.x(), (long) second.x());
        long minY = Math.min((long) first.y(), (long) second.y());
        long maxY = Math.max((long) first.y(), (long) second.y());
        long minZ = Math.min((long) first.z(), (long) second.z());
        long maxZ = Math.max((long) first.z(), (long) second.z());

        switch (direction) {
            case EAST -> maxX = clampUpper(minX, Math.addExact(maxX, (long) amount));
            case WEST -> minX = clampLower(Math.subtractExact(minX, (long) amount), maxX);
            case UP -> maxY = clampUpper(minY, Math.addExact(maxY, (long) amount));
            case DOWN -> minY = clampLower(Math.subtractExact(minY, (long) amount), maxY);
            case SOUTH -> maxZ = clampUpper(minZ, Math.addExact(maxZ, (long) amount));
            case NORTH -> minZ = clampLower(Math.subtractExact(minZ, (long) amount), maxZ);
        }
        return fromLongCorners(minX, minY, minZ, maxX, maxY, maxZ);
    }

    /**
     * Expands the vertical span of the selection to cover {@code [minY, maxYInclusive]}.
     */
    public Selection expandVert(int minY, int maxYInclusive) {
        requireComplete();
        if (maxYInclusive < minY) {
            throw new IllegalArgumentException("maxYInclusive must be >= minY");
        }
        long minX = Math.min((long) first.x(), (long) second.x());
        long maxX = Math.max((long) first.x(), (long) second.x());
        long minZ = Math.min((long) first.z(), (long) second.z());
        long maxZ = Math.max((long) first.z(), (long) second.z());
        return fromLongCorners(minX, minY, minZ, maxX, maxYInclusive, maxZ);
    }

    /**
     * Contracts the selection by pulling the face opposite {@code direction} inward in {@code direction}
     * by {@code amount} blocks (clamped to a minimum 1-block thickness along that axis).
     */
    public Selection contract(SelectionDirection direction, int amount) {
        Objects.requireNonNull(direction, "direction");
        requireComplete();
        long minX = Math.min((long) first.x(), (long) second.x());
        long maxX = Math.max((long) first.x(), (long) second.x());
        long minY = Math.min((long) first.y(), (long) second.y());
        long maxY = Math.max((long) first.y(), (long) second.y());
        long minZ = Math.min((long) first.z(), (long) second.z());
        long maxZ = Math.max((long) first.z(), (long) second.z());

        switch (direction) {
            case EAST -> minX = clampLower(Math.addExact(minX, (long) amount), maxX);
            case WEST -> maxX = clampUpper(minX, Math.subtractExact(maxX, (long) amount));
            case UP -> minY = clampLower(Math.addExact(minY, (long) amount), maxY);
            case DOWN -> maxY = clampUpper(minY, Math.subtractExact(maxY, (long) amount));
            case SOUTH -> minZ = clampLower(Math.addExact(minZ, (long) amount), maxZ);
            case NORTH -> maxZ = clampUpper(minZ, Math.subtractExact(maxZ, (long) amount));
        }
        return fromLongCorners(minX, minY, minZ, maxX, maxY, maxZ);
    }

    /**
     * Shifts both corners of the selection by {@code amount} blocks in {@code direction}.
     */
    public Selection shift(SelectionDirection direction, int amount) {
        Objects.requireNonNull(direction, "direction");
        requireComplete();
        long dx = (long) direction.dx() * (long) amount;
        long dy = (long) direction.dy() * (long) amount;
        long dz = (long) direction.dz() * (long) amount;
        Point shiftedFirst = new Point(
                Math.toIntExact(Math.addExact((long) first.x(), dx)),
                Math.toIntExact(Math.addExact((long) first.y(), dy)),
                Math.toIntExact(Math.addExact((long) first.z(), dz))
        );
        Point shiftedSecond = new Point(
                Math.toIntExact(Math.addExact((long) second.x(), dx)),
                Math.toIntExact(Math.addExact((long) second.y(), dy)),
                Math.toIntExact(Math.addExact((long) second.z(), dz))
        );
        return new Selection(shiftedFirst, shiftedSecond);
    }

    private static long clampUpper(long min, long candidateMax) {
        return Math.max(min, candidateMax);
    }

    private static long clampLower(long candidateMin, long max) {
        return Math.min(candidateMin, max);
    }

    private static Selection fromLongCorners(long minX, long minY, long minZ, long maxX, long maxY, long maxZ) {
        return new Selection(
                new Point(Math.toIntExact(minX), Math.toIntExact(minY), Math.toIntExact(minZ)),
                new Point(Math.toIntExact(maxX), Math.toIntExact(maxY), Math.toIntExact(maxZ))
        );
    }

    private void requireComplete() {
        if (!isComplete()) {
            throw new IllegalStateException("Selection is incomplete");
        }
    }

    private static long axisLength(int a, int b) {
        long min = Math.min((long) a, (long) b);
        long max = Math.max((long) a, (long) b);
        return max - min + 1L;
    }
}
