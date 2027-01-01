package com.alma.almaedit.geometry;

import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionBounds;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 2D polygon extruded vertically between {@code minY} and {@code maxY} (inclusive).
 */
public final class PolygonPrismShape implements RegionShape {
    private final List<Selection.Point> vertices;
    private final int minY;
    private final int maxY;
    private final SelectionBounds bounds;

    public PolygonPrismShape(List<Selection.Point> vertices, int minY, int maxY) {
        Objects.requireNonNull(vertices, "vertices");
        if (vertices.size() < 3) {
            throw new IllegalArgumentException("Polygon selection requires at least 3 vertices");
        }
        if (maxY < minY) {
            throw new IllegalArgumentException("maxY must be >= minY");
        }
        this.vertices = List.copyOf(vertices);
        this.minY = minY;
        this.maxY = maxY;
        long minX = Long.MAX_VALUE;
        long maxX = Long.MIN_VALUE;
        long minZ = Long.MAX_VALUE;
        long maxZ = Long.MIN_VALUE;
        for (Selection.Point v : this.vertices) {
            minX = Math.min(minX, v.x());
            maxX = Math.max(maxX, v.x());
            minZ = Math.min(minZ, v.z());
            maxZ = Math.max(maxZ, v.z());
        }
        this.bounds = new SelectionBounds(minX, minY, minZ, maxX + 1L, (long) maxY + 1L, maxZ + 1L);
    }

    public List<Selection.Point> vertices() {
        return vertices;
    }

    @Override
    public long estimatedVolume() {
        return Math.multiplyExact(Math.multiplyExact(bounds.sizeX(), bounds.sizeY()), bounds.sizeZ());
    }

    @Override
    public SelectionBounds boundingBox() {
        return bounds;
    }

    @Override
    public boolean contains(Selection.Point point) {
        Objects.requireNonNull(point, "point");
        if (point.y() < minY || point.y() > maxY) {
            return false;
        }
        return contains2D(point.x(), point.z());
    }

    private boolean contains2D(int px, int pz) {
        int n = vertices.size();
        boolean inside = false;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            int xi = vertices.get(i).x();
            int zi = vertices.get(i).z();
            int xj = vertices.get(j).x();
            int zj = vertices.get(j).z();

            if (isPointOnSegment(px, pz, xi, zi, xj, zj)) {
                return true;
            }
            boolean intersect = ((zi > pz) != (zj > pz))
                    && (px < (double) (xj - xi) * (pz - zi) / (double) (zj - zi) + xi);
            if (intersect) {
                inside = !inside;
            }
        }
        return inside;
    }

    private static boolean isPointOnSegment(long px, long pz, long x1, long z1, long x2, long z2) {
        long cross = (pz - z1) * (x2 - x1) - (px - x1) * (z2 - z1);
        if (cross != 0) {
            return false;
        }
        return px >= Math.min(x1, x2) && px <= Math.max(x1, x2)
                && pz >= Math.min(z1, z2) && pz <= Math.max(z1, z2);
    }

    @Override
    public List<Selection.Point> points() {
        List<Selection.Point> result = new ArrayList<>();
        for (long x = bounds.minX(); x < bounds.maxX(); x++) {
            for (long z = bounds.minZ(); z < bounds.maxZ(); z++) {
                if (!contains2D((int) x, (int) z)) {
                    continue;
                }
                for (long y = minY; y <= maxY; y++) {
                    result.add(new Selection.Point((int) x, (int) y, (int) z));
                }
            }
        }
        return List.copyOf(result);
    }
}
