package com.alma.almaedit.geometry;

import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionBounds;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Pure-Java factories for walls, outlines, lines, and selection-mode shapes.
 */
public final class RegionShapes {
    private RegionShapes() {
    }

    public static Optional<RegionShape> fromSelection(
            SelectionShapeType type,
            Selection selection,
            List<Selection.Point> polyPoints
    ) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(selection, "selection");
        return switch (type) {
            case CUBOID -> selection.isComplete() ? Optional.of(new CuboidShape(selection)) : Optional.empty();
            case SPHERE -> {
                if (!selection.isComplete()) {
                    yield Optional.empty();
                }
                Selection.Point center = selection.first();
                Selection.Point edge = selection.second();
                double dx = (double) edge.x() - center.x();
                double dy = (double) edge.y() - center.y();
                double dz = (double) edge.z() - center.z();
                int radius = (int) Math.min(Integer.MAX_VALUE / 4, Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz)));
                yield Optional.of(new SphereShape(center, radius, false));
            }
            case CYLINDER -> {
                if (!selection.isComplete()) {
                    yield Optional.empty();
                }
                Selection.Point p1 = selection.first();
                Selection.Point p2 = selection.second();
                double dx = (double) p2.x() - p1.x();
                double dz = (double) p2.z() - p1.z();
                int radius = (int) Math.min(Integer.MAX_VALUE / 4, Math.round(Math.sqrt(dx * dx + dz * dz)));
                int minY = Math.min(p1.y(), p2.y());
                int height = (int) Math.min(Integer.MAX_VALUE / 4, Math.abs((long) p2.y() - p1.y()) + 1L);
                yield Optional.of(new CylinderShape(new Selection.Point(p1.x(), minY, p1.z()), radius, height, false));
            }
            case POLY -> {
                if (polyPoints == null || polyPoints.size() < 3) {
                    yield Optional.empty();
                }
                int minY = Integer.MAX_VALUE;
                int maxY = Integer.MIN_VALUE;
                for (Selection.Point p : polyPoints) {
                    minY = Math.min(minY, p.y());
                    maxY = Math.max(maxY, p.y());
                }
                yield Optional.of(new PolygonPrismShape(polyPoints, minY, maxY));
            }
        };
    }

    /**
     * Four vertical boundary walls of a cuboid selection (excluding top and bottom interiors).
     */
    public static RegionShape walls(Selection selection) {
        SelectionBounds bounds = SelectionBounds.of(selection);
        return new RegionShape() {
            @Override
            public long estimatedVolume() {
                long sx = bounds.sizeX();
                long sy = bounds.sizeY();
                long sz = bounds.sizeZ();
                long perim = (sx <= 2 || sz <= 2)
                        ? Math.multiplyExact(sx, sz)
                        : Math.multiplyExact(2L, Math.addExact(sx, sz - 2L));
                return Math.multiplyExact(perim, sy);
            }

            @Override
            public SelectionBounds boundingBox() {
                return bounds;
            }

            @Override
            public boolean contains(Selection.Point p) {
                if (p.x() < bounds.minX() || p.x() >= bounds.maxX()
                        || p.y() < bounds.minY() || p.y() >= bounds.maxY()
                        || p.z() < bounds.minZ() || p.z() >= bounds.maxZ()) {
                    return false;
                }
                return p.x() == bounds.minX() || p.x() == bounds.maxX() - 1L
                        || p.z() == bounds.minZ() || p.z() == bounds.maxZ() - 1L;
            }

            @Override
            public List<Selection.Point> points() {
                List<Selection.Point> pts = new ArrayList<>();
                for (long x = bounds.minX(); x < bounds.maxX(); x++) {
                    for (long y = bounds.minY(); y < bounds.maxY(); y++) {
                        for (long z = bounds.minZ(); z < bounds.maxZ(); z++) {
                            if (x == bounds.minX() || x == bounds.maxX() - 1L
                                    || z == bounds.minZ() || z == bounds.maxZ() - 1L) {
                                pts.add(new Selection.Point((int) x, (int) y, (int) z));
                            }
                        }
                    }
                }
                return List.copyOf(pts);
            }
        };
    }

    /**
     * All six boundary faces of a cuboid selection (hollow box shell).
     */
    public static RegionShape outline(Selection selection) {
        SelectionBounds bounds = SelectionBounds.of(selection);
        return new RegionShape() {
            @Override
            public long estimatedVolume() {
                long sx = bounds.sizeX();
                long sy = bounds.sizeY();
                long sz = bounds.sizeZ();
                long total = Math.multiplyExact(Math.multiplyExact(sx, sy), sz);
                if (sx <= 2 || sy <= 2 || sz <= 2) {
                    return total;
                }
                long interior = Math.multiplyExact(Math.multiplyExact(sx - 2L, sy - 2L), sz - 2L);
                return total - interior;
            }

            @Override
            public SelectionBounds boundingBox() {
                return bounds;
            }

            @Override
            public boolean contains(Selection.Point p) {
                if (p.x() < bounds.minX() || p.x() >= bounds.maxX()
                        || p.y() < bounds.minY() || p.y() >= bounds.maxY()
                        || p.z() < bounds.minZ() || p.z() >= bounds.maxZ()) {
                    return false;
                }
                return p.x() == bounds.minX() || p.x() == bounds.maxX() - 1L
                        || p.y() == bounds.minY() || p.y() == bounds.maxY() - 1L
                        || p.z() == bounds.minZ() || p.z() == bounds.maxZ() - 1L;
            }

            @Override
            public List<Selection.Point> points() {
                List<Selection.Point> pts = new ArrayList<>();
                for (long x = bounds.minX(); x < bounds.maxX(); x++) {
                    for (long y = bounds.minY(); y < bounds.maxY(); y++) {
                        for (long z = bounds.minZ(); z < bounds.maxZ(); z++) {
                            if (x == bounds.minX() || x == bounds.maxX() - 1L
                                    || y == bounds.minY() || y == bounds.maxY() - 1L
                                    || z == bounds.minZ() || z == bounds.maxZ() - 1L) {
                                pts.add(new Selection.Point((int) x, (int) y, (int) z));
                            }
                        }
                    }
                }
                return List.copyOf(pts);
            }
        };
    }

    /**
     * Wraps a fixed list of points (e.g. a 3D line) as a {@link RegionShape}.
     */
    public static RegionShape pointList(List<Selection.Point> points) {
        List<Selection.Point> copy = List.copyOf(points);
        if (copy.isEmpty()) {
            throw new IllegalArgumentException("Point list must not be empty");
        }
        long minX = Long.MAX_VALUE, minY = Long.MAX_VALUE, minZ = Long.MAX_VALUE;
        long maxX = Long.MIN_VALUE, maxY = Long.MIN_VALUE, maxZ = Long.MIN_VALUE;
        for (Selection.Point p : copy) {
            minX = Math.min(minX, p.x());
            minY = Math.min(minY, p.y());
            minZ = Math.min(minZ, p.z());
            maxX = Math.max(maxX, p.x());
            maxY = Math.max(maxY, p.y());
            maxZ = Math.max(maxZ, p.z());
        }
        SelectionBounds bounds = new SelectionBounds(minX, minY, minZ, maxX + 1L, maxY + 1L, maxZ + 1L);
        return new RegionShape() {
            @Override
            public long estimatedVolume() {
                return copy.size();
            }

            @Override
            public SelectionBounds boundingBox() {
                return bounds;
            }

            @Override
            public boolean contains(Selection.Point point) {
                return copy.contains(point);
            }

            @Override
            public List<Selection.Point> points() {
                return copy;
            }
        };
    }
}
