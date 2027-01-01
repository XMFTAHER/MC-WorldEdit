package com.alma.almaedit.geometry;

import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionBounds;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class SphereShape implements RegionShape {
    private final Selection.Point center;
    private final int radius;
    private final boolean hollow;
    private final double thresholdSq;
    private final SelectionBounds bounds;

    public SphereShape(Selection.Point center, int radius, boolean hollow) {
        this.center = Objects.requireNonNull(center, "center");
        if (radius < 0) {
            throw new IllegalArgumentException("Sphere radius must be non-negative: " + radius);
        }
        this.radius = radius;
        this.hollow = hollow;
        double effective = radius + 0.5;
        this.thresholdSq = effective * effective;
        long cx = center.x();
        long cy = center.y();
        long cz = center.z();
        this.bounds = new SelectionBounds(
                cx - radius, cy - radius, cz - radius,
                cx + radius + 1L, cy + radius + 1L, cz + radius + 1L
        );
    }

    public Selection.Point center() {
        return center;
    }

    public int radius() {
        return radius;
    }

    public boolean hollow() {
        return hollow;
    }

    private boolean inSolid(long dx, long dy, long dz) {
        return (double) dx * dx + (double) dy * dy + (double) dz * dz <= thresholdSq;
    }

    @Override
    public long estimatedVolume() {
        if (radius == 0) {
            return 1L;
        }
        if (hollow) {
            double r = radius + 0.5;
            long surfaceEstimate = Math.max(1L, Math.round(4.0 * Math.PI * r * r * 1.5));
            long solidEstimate = Math.round((4.0 / 3.0) * Math.PI * r * r * r) + 1L;
            return Math.min(surfaceEstimate, solidEstimate);
        }
        double r = radius + 0.5;
        double vol = (4.0 / 3.0) * Math.PI * r * r * r;
        if (vol > Long.MAX_VALUE / 2.0) {
            throw new ArithmeticException("Sphere volume overflow");
        }
        return Math.max(1L, Math.round(vol));
    }

    @Override
    public SelectionBounds boundingBox() {
        return bounds;
    }

    @Override
    public boolean contains(Selection.Point point) {
        Objects.requireNonNull(point, "point");
        long dx = (long) point.x() - center.x();
        long dy = (long) point.y() - center.y();
        long dz = (long) point.z() - center.z();
        if (!inSolid(dx, dy, dz)) {
            return false;
        }
        if (!hollow) {
            return true;
        }
        return !inSolid(dx + 1, dy, dz) || !inSolid(dx - 1, dy, dz)
                || !inSolid(dx, dy + 1, dz) || !inSolid(dx, dy - 1, dz)
                || !inSolid(dx, dy, dz + 1) || !inSolid(dx, dy, dz - 1);
    }

    @Override
    public List<Selection.Point> points() {
        List<Selection.Point> result = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (!inSolid(dx, dy, dz)) {
                        continue;
                    }
                    if (hollow && inSolid(dx + 1, dy, dz) && inSolid(dx - 1, dy, dz)
                            && inSolid(dx, dy + 1, dz) && inSolid(dx, dy - 1, dz)
                            && inSolid(dx, dy, dz + 1) && inSolid(dx, dy, dz - 1)) {
                        continue;
                    }
                    long px = (long) center.x() + dx;
                    long py = (long) center.y() + dy;
                    long pz = (long) center.z() + dz;
                    result.add(new Selection.Point(Math.toIntExact(px), Math.toIntExact(py), Math.toIntExact(pz)));
                }
            }
        }
        return List.copyOf(result);
    }
}
