package com.alma.almaedit.geometry;

import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionBounds;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class CuboidShape implements RegionShape {
    private final SelectionBounds bounds;

    public CuboidShape(Selection selection) {
        Objects.requireNonNull(selection, "selection");
        this.bounds = SelectionBounds.of(selection);
    }

    public CuboidShape(SelectionBounds bounds) {
        this.bounds = Objects.requireNonNull(bounds, "bounds");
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
        return point.x() >= bounds.minX() && point.x() < bounds.maxX()
                && point.y() >= bounds.minY() && point.y() < bounds.maxY()
                && point.z() >= bounds.minZ() && point.z() < bounds.maxZ();
    }

    @Override
    public List<Selection.Point> points() {
        long vol = estimatedVolume();
        List<Selection.Point> result = new ArrayList<>((int) Math.min(vol, Integer.MAX_VALUE));
        for (long x = bounds.minX(); x < bounds.maxX(); x++) {
            for (long y = bounds.minY(); y < bounds.maxY(); y++) {
                for (long z = bounds.minZ(); z < bounds.maxZ(); z++) {
                    result.add(new Selection.Point((int) x, (int) y, (int) z));
                }
            }
        }
        return List.copyOf(result);
    }
}
