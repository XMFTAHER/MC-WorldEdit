package com.alma.almaedit.geometry;

import java.util.Objects;

/**
 * Pure-Java 2D terrain heightmap box-filter smoothing kernel.
 */
public final class HeightMapSmoother {
    private HeightMapSmoother() {
    }

    /**
     * Smooths a 2D height grid in-place for {@code iterations} passes using a 3x3 average kernel.
     * Columns with {@code heights[x][z] == Integer.MIN_VALUE} are treated as void/no-surface and ignored.
     */
    public static int[][] smooth(int[][] initialHeights, int iterations, int minY, int maxY) {
        Objects.requireNonNull(initialHeights, "initialHeights");
        if (iterations <= 0) {
            throw new IllegalArgumentException("iterations must be positive: " + iterations);
        }
        int width = initialHeights.length;
        int depth = width == 0 ? 0 : initialHeights[0].length;
        int[][] current = new int[width][depth];
        for (int x = 0; x < width; x++) {
            System.arraycopy(initialHeights[x], 0, current[x], 0, depth);
        }

        for (int iter = 0; iter < iterations; iter++) {
            int[][] next = new int[width][depth];
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < depth; z++) {
                    if (current[x][z] == Integer.MIN_VALUE) {
                        next[x][z] = Integer.MIN_VALUE;
                        continue;
                    }
                    long sum = 0L;
                    int count = 0;
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx;
                        if (nx < 0 || nx >= width) {
                            continue;
                        }
                        for (int dz = -1; dz <= 1; dz++) {
                            int nz = z + dz;
                            if (nz < 0 || nz >= depth) {
                                continue;
                            }
                            int h = current[nx][nz];
                            if (h != Integer.MIN_VALUE) {
                                sum += h;
                                count++;
                            }
                        }
                    }
                    int avg = count == 0 ? current[x][z] : (int) Math.round((double) sum / count);
                    next[x][z] = Math.max(minY, Math.min(maxY, avg));
                }
            }
            current = next;
        }
        return current;
    }
}
