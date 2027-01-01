package com.alma.almaedit.geometry;

import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionBounds;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class CylinderShape implements RegionShape {
    private final Selection.Point baseCenter;
    private final int radius;
    private final int height;
    private final boolean hollow;
    private final double thresholdSq;
    private final SelectionBounds bounds;

    public CylinderShape(Selection.Point baseCenter, int radius, int height, boolean hollow) {
        this.baseCenter = Objects.requireNonNull(baseCenter, "baseCenter");
        if (radius < 0) {
            throw new IllegalArgumentException("Cylinder radius must be non-negative: " + radius);
        }
        if (height <= 0) {
            throw new IllegalArgumentException("Cylinder height must be positive: " + height);
        }
        this.radius = radius;
        this.height = height;
        this.hollow = hollow;
        double effective = radius + 0.5;
        this.thresholdSq = effective * effective;
        long cx = baseCenter.x();
        long cy = baseCenter.y();
        long cz = baseCenter.z();
        this.bounds = new SelectionBounds(
                cx - radius, cy, cz - radius,
                cx + radius + 1L, cy + height, cz + radius + 1L
        );
    }

    public Selection.Point baseCenter() {
        return baseCenter;
    }

    public int radius() {
        return radius;
    }

    public int height() {
        return height;
    }

    public boolean hollow() {
        return hollow;
    }

    private boolean inDisk(long dx, long dz) {
        return (double) dx * dx + (double) dz * dz <= thresholdSq;
    }

    @Override
    public long estimatedVolume() {
        if (radius == 0) {
            return height;
        }
        double r = radius + 0.5;
        double layer = hollow ? Math.min(Math.PI * r * r, 2.0 * Math.PI * r * 1.5) : Math.PI * r * r;
        double total = layer * height;
        if (total > Long.MAX_VALUE / 2.0) {
            throw new ArithmeticException("Cylinder volume overflow");
        }
        return Math.max(height, Math.round(total));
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
        long dx = (long) point.x() - baseCenter.x();
        long dz = (long) point.z() - baseCenter.z();
        if (!inDisk(dx, dz)) {
            return false;
        }
        if (!hollow) {
            return true;
        }
        return !inDisk(dx + 1, dz) || !inDisk(dx - 1, dz) || !inDisk(dx, dz + 1) || !inDisk(dx, dz - 1);
    }

    @Override
    public List<Selection.Point> points() {
        List<Selection.Point> result = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (!inDisk(dx, dz)) {
                    continue;
                }
                if (hollow && inDisk(dx + 1, dz) && inDisk(dx - 1, dz)
                        && inDisk(dx, dz + 1) && inDisk(dx, dz - 1)) {
                    continue;
                }
                int px = Math.toIntExact((long) baseCenter.x() + dx);
                int pz = Math.toIntExact((long) baseCenter.z() + dz);
                for (int dy = 0; dy < height; dy++) {
                    int py = Math.toIntExact((long) baseCenter.y() + dy);
                    result.add(new Selection.Point(px, py, pz));
                }
            }
        }
        return List.copyOf(result);
    }
}
