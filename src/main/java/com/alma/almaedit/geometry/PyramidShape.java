package com.alma.almaedit.geometry;

import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionBounds;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class PyramidShape implements RegionShape {
    private final Selection.Point baseCenter;
    private final int height;
    private final boolean hollow;
    private final SelectionBounds bounds;

    public PyramidShape(Selection.Point baseCenter, int height, boolean hollow) {
        this.baseCenter = Objects.requireNonNull(baseCenter, "baseCenter");
        if (height <= 0) {
            throw new IllegalArgumentException("Pyramid height must be positive: " + height);
        }
        this.height = height;
        this.hollow = hollow;
        int baseRadius = height - 1;
        long cx = baseCenter.x();
        long cy = baseCenter.y();
        long cz = baseCenter.z();
        this.bounds = new SelectionBounds(
                cx - baseRadius, cy, cz - baseRadius,
                cx + baseRadius + 1L, cy + height, cz + baseRadius + 1L
        );
    }

    @Override
    public long estimatedVolume() {
        long total = 0L;
        for (int dy = 0; dy < height; dy++) {
            long r = height - 1L - dy;
            long side = 2L * r + 1L;
            long layer = hollow
                    ? (r == 0 ? 1L : 4L * (side - 1L))
                    : Math.multiplyExact(side, side);
            total = Math.addExact(total, layer);
        }
        return total;
    }

    @Override
    public SelectionBounds boundingBox() {
        return bounds;
    }

    @Override
    public boolean contains(Selection.Point point) {
        Objects.requireNonNull(point, "point");
        long dy = (long) point.y() - baseCenter.y();
        if (dy < 0 || dy >= height) {
            return false;
        }
        long r = height - 1L - dy;
        long dx = Math.abs((long) point.x() - baseCenter.x());
        long dz = Math.abs((long) point.z() - baseCenter.z());
        if (dx > r || dz > r) {
            return false;
        }
        return !hollow || dx == r || dz == r;
    }

    @Override
    public List<Selection.Point> points() {
        List<Selection.Point> result = new ArrayList<>();
        for (int dy = 0; dy < height; dy++) {
            int r = height - 1 - dy;
            int py = Math.toIntExact((long) baseCenter.y() + dy);
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (hollow && Math.abs(dx) != r && Math.abs(dz) != r) {
                        continue;
                    }
                    int px = Math.toIntExact((long) baseCenter.x() + dx);
                    int pz = Math.toIntExact((long) baseCenter.z() + dz);
                    result.add(new Selection.Point(px, py, pz));
                }
            }
        }
        return List.copyOf(result);
    }
}
