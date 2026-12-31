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
