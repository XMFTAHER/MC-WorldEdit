package com.alma.almaedit.selection;

import com.alma.almaedit.geometry.SelectionShapeType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SelectionSession {
    private final Map<UUID, Map<String, Selection>> selections = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, SelectionShapeType>> shapeTypes = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, List<Selection.Point>>> polyPoints = new ConcurrentHashMap<>();

    public Selection get(UUID playerId, String dimensionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        Map<String, Selection> byDimension = selections.get(playerId);
        if (byDimension == null) {
            return Selection.empty();
        }
        return byDimension.getOrDefault(dimensionId, Selection.empty());
    }

    public void set(UUID playerId, String dimensionId, Selection selection) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        Objects.requireNonNull(selection, "selection");
        selections.computeIfAbsent(playerId, ignored -> new ConcurrentHashMap<>())
                .put(dimensionId, selection);
    }

    public void deselect(UUID playerId, String dimensionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        Map<String, Selection> byDimension = selections.get(playerId);
        if (byDimension != null) {
            byDimension.remove(dimensionId);
        }
        Map<String, List<Selection.Point>> byPoly = polyPoints.get(playerId);
        if (byPoly != null) {
            byPoly.remove(dimensionId);
        }
    }

    public SelectionShapeType getShapeType(UUID playerId, String dimensionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        Map<String, SelectionShapeType> byDimension = shapeTypes.get(playerId);
        if (byDimension == null) {
            return SelectionShapeType.CUBOID;
        }
        return byDimension.getOrDefault(dimensionId, SelectionShapeType.CUBOID);
    }

    public void setShapeType(UUID playerId, String dimensionId, SelectionShapeType shapeType) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        Objects.requireNonNull(shapeType, "shapeType");
        shapeTypes.computeIfAbsent(playerId, ignored -> new ConcurrentHashMap<>())
                .put(dimensionId, shapeType);
    }

    public List<Selection.Point> getPolyPoints(UUID playerId, String dimensionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        Map<String, List<Selection.Point>> byDimension = polyPoints.get(playerId);
        if (byDimension == null) {
            return List.of();
        }
        return byDimension.getOrDefault(dimensionId, List.of());
    }

    public List<Selection.Point> startPoly(UUID playerId, String dimensionId, Selection.Point firstPoint) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        Objects.requireNonNull(firstPoint, "firstPoint");
        List<Selection.Point> list = List.of(firstPoint);
        polyPoints.computeIfAbsent(playerId, ignored -> new ConcurrentHashMap<>()).put(dimensionId, list);
        return list;
    }

    public List<Selection.Point> addPolyPoint(UUID playerId, String dimensionId, Selection.Point point) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");
        Objects.requireNonNull(point, "point");
        List<Selection.Point> updated = new ArrayList<>(getPolyPoints(playerId, dimensionId));
        updated.add(point);
        List<Selection.Point> immutable = List.copyOf(updated);
        polyPoints.computeIfAbsent(playerId, ignored -> new ConcurrentHashMap<>()).put(dimensionId, immutable);
        return immutable;
    }

    public void remove(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        selections.remove(playerId);
        shapeTypes.remove(playerId);
        polyPoints.remove(playerId);
    }

    public void clear() {
        selections.clear();
        shapeTypes.clear();
        polyPoints.clear();
    }
}
