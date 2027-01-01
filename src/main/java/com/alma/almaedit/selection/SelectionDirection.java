package com.alma.almaedit.selection;

import java.util.Locale;
import java.util.Optional;

/**
 * Pure-Java 3D cardinal direction matching Minecraft's coordinate system
 * (+X = East, -X = West, +Y = Up, -Y = Down, +Z = South, -Z = North).
 */
public enum SelectionDirection {
    NORTH(0, 0, -1, Axis.Z, "north"),
    SOUTH(0, 0, 1, Axis.Z, "south"),
    EAST(1, 0, 0, Axis.X, "east"),
    WEST(-1, 0, 0, Axis.X, "west"),
    UP(0, 1, 0, Axis.Y, "up"),
    DOWN(0, -1, 0, Axis.Y, "down");

    public enum Axis {
        X, Y, Z
    }

    private final int dx;
    private final int dy;
    private final int dz;
    private final Axis axis;
    private final String canonicalName;

    SelectionDirection(int dx, int dy, int dz, Axis axis, String canonicalName) {
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
        this.axis = axis;
        this.canonicalName = canonicalName;
    }

    public int dx() {
        return dx;
    }

    public int dy() {
        return dy;
    }

    public int dz() {
        return dz;
    }

    public Axis axis() {
        return axis;
    }

    public String canonicalName() {
        return canonicalName;
    }

    public SelectionDirection opposite() {
        return switch (this) {
            case NORTH -> SOUTH;
            case SOUTH -> NORTH;
            case EAST -> WEST;
            case WEST -> EAST;
            case UP -> DOWN;
            case DOWN -> UP;
        };
    }

    public static Optional<SelectionDirection> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "n", "north" -> Optional.of(NORTH);
            case "s", "south" -> Optional.of(SOUTH);
            case "e", "east" -> Optional.of(EAST);
            case "w", "west" -> Optional.of(WEST);
            case "u", "up" -> Optional.of(UP);
            case "d", "down" -> Optional.of(DOWN);
            default -> Optional.empty();
        };
    }

    /**
     * Resolves the closest cardinal direction from Minecraft player look angles:
     * {@code yRot} (yaw: 0 = South, 90 = West, 180/-180 = North, 270/-90 = East)
     * and {@code xRot} (pitch: -90 = straight Up, +90 = straight Down).
     */
    public static SelectionDirection fromLook(float yRot, float xRot) {
        if (xRot <= -45.0F) {
            return UP;
        }
        if (xRot >= 45.0F) {
            return DOWN;
        }
        return horizontalFromYaw(yRot);
    }

    public static SelectionDirection horizontalFromYaw(float yRot) {
        float wrapped = ((yRot % 360.0F) + 360.0F) % 360.0F;
        if (wrapped >= 315.0F || wrapped < 45.0F) {
            return SOUTH;
        }
        if (wrapped < 135.0F) {
            return WEST;
        }
        if (wrapped < 225.0F) {
            return NORTH;
        }
        return EAST;
    }
}
