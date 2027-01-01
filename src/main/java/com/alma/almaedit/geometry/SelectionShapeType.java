package com.alma.almaedit.geometry;

import java.util.Locale;
import java.util.Optional;

public enum SelectionShapeType {
    CUBOID("cuboid"),
    SPHERE("sphere"),
    CYLINDER("cyl"),
    POLY("poly");

    private final String id;

    SelectionShapeType(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static Optional<SelectionShapeType> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "cuboid", "box" -> Optional.of(CUBOID);
            case "sphere", "ellipsoid" -> Optional.of(SPHERE);
            case "cyl", "cylinder" -> Optional.of(CYLINDER);
            case "poly", "polygon" -> Optional.of(POLY);
            default -> Optional.empty();
        };
    }
}
