package com.alma.almaedit.geometry;

import com.alma.almaedit.selection.Selection;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure-Java 3D integer Bresenham line rasterizer connecting two block coordinates inclusively.
 */
public final class BresenhamLine {
    private BresenhamLine() {
    }

    public static List<Selection.Point> trace(Selection.Point start, Selection.Point end) {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");

        long x1 = start.x();
        long y1 = start.y();
        long z1 = start.z();
        long x2 = end.x();
        long y2 = end.y();
        long z2 = end.z();

        long dx = Math.abs(x2 - x1);
        long dy = Math.abs(y2 - y1);
        long dz = Math.abs(z2 - z1);
        long xs = x2 > x1 ? 1L : -1L;
        long ys = y2 > y1 ? 1L : -1L;
        long zs = z2 > z1 ? 1L : -1L;

        List<Selection.Point> points = new ArrayList<>();
        points.add(start);

        if (dx >= dy && dx >= dz) {
            long p1 = 2L * dy - dx;
            long p2 = 2L * dz - dx;
            while (x1 != x2) {
                x1 += xs;
                if (p1 >= 0) {
                    y1 += ys;
                    p1 -= 2L * dx;
                }
                if (p2 >= 0) {
                    z1 += zs;
                    p2 -= 2L * dx;
                }
                p1 += 2L * dy;
                p2 += 2L * dz;
                points.add(new Selection.Point((int) x1, (int) y1, (int) z1));
            }
        } else if (dy >= dx && dy >= dz) {
            long p1 = 2L * dx - dy;
            long p2 = 2L * dz - dy;
            while (y1 != y2) {
                y1 += ys;
                if (p1 >= 0) {
                    x1 += xs;
                    p1 -= 2L * dy;
                }
                if (p2 >= 0) {
                    z1 += zs;
                    p2 -= 2L * dy;
                }
                p1 += 2L * dx;
                p2 += 2L * dz;
                points.add(new Selection.Point((int) x1, (int) y1, (int) z1));
            }
        } else {
            long p1 = 2L * dy - dz;
            long p2 = 2L * dx - dz;
            while (z1 != z2) {
                z1 += zs;
                if (p1 >= 0) {
                    y1 += ys;
                    p1 -= 2L * dz;
                }
                if (p2 >= 0) {
                    x1 += xs;
                    p2 -= 2L * dz;
                }
                p1 += 2L * dy;
                p2 += 2L * dx;
                points.add(new Selection.Point((int) x1, (int) y1, (int) z1));
            }
        }
        return List.copyOf(points);
    }
}
