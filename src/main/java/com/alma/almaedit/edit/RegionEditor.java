package com.alma.almaedit.edit;

import com.alma.almaedit.geometry.CuboidShape;
import com.alma.almaedit.geometry.HeightMapSmoother;
import com.alma.almaedit.geometry.RegionShape;
import com.alma.almaedit.pattern.BlockMask;
import com.alma.almaedit.pattern.BlockPattern;
import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionBounds;
import com.alma.almaedit.selection.SelectionDirection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;

public final class RegionEditor {
    public static final long MAX_VOLUME = 4096L;

    public record PlanResult<S>(
            EditResult<S> immediateResult,
            List<BlockChange<S>> plannedChanges,
            long volume
    ) {
        public boolean hasPlannedChanges() {
            return immediateResult == null && plannedChanges != null && !plannedChanges.isEmpty();
        }
    }

    public record DistributionResult<S>(
            EditResult<S> error,
            long totalBlocks,
            List<Map.Entry<S, Integer>> entries
    ) {
        public boolean isSuccess() {
            return error == null;
        }
    }

    private RegionEditor() {
    }

    // ---- Backward-compatible overloads ----

    public static <S> EditResult<S> fill(
            Selection selection,
            S targetState,
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId
    ) {
        return fill(selection, BlockPattern.single(targetState), world, history, playerId, dimensionId,
                new Random(), MAX_VOLUME);
    }

    public static <S> EditResult<S> fill(
            Selection selection,
            BlockPattern<S> pattern,
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId,
            RandomGenerator random,
            long maxVolume
    ) {
        Objects.requireNonNull(selection, "selection");
        if (!selection.isComplete()) {
            return EditResult.incompleteSelection();
        }
        return fillShape(new CuboidShape(selection), pattern, world, history, playerId, dimensionId, random, maxVolume);
    }

    public static <S> EditResult<S> replace(
            Selection selection,
            S sourceState,
            S targetState,
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId
    ) {
        return replace(selection, BlockMask.exact(sourceState), BlockPattern.single(targetState),
                world, history, playerId, dimensionId, new Random(), MAX_VOLUME);
    }

    public static <S> EditResult<S> replace(
            Selection selection,
            BlockMask<S> mask,
            BlockPattern<S> pattern,
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId,
            RandomGenerator random,
            long maxVolume
    ) {
        Objects.requireNonNull(selection, "selection");
        if (!selection.isComplete()) {
            return EditResult.incompleteSelection();
        }
        return replaceShape(new CuboidShape(selection), mask, pattern, world, history, playerId, dimensionId, random, maxVolume);
    }

    // ---- Generalized shape fill & replace ----

    public static <S> EditResult<S> fillShape(
            RegionShape shape,
            BlockPattern<S> pattern,
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId,
            RandomGenerator random,
            long maxVolume
    ) {
        PlanResult<S> plan = planShapeEdit(shape, null, pattern, world, random, maxVolume);
        return applyPlan(plan, world, history, playerId, dimensionId);
    }

    public static <S> EditResult<S> replaceShape(
            RegionShape shape,
            BlockMask<S> mask,
            BlockPattern<S> pattern,
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId,
            RandomGenerator random,
            long maxVolume
    ) {
        Objects.requireNonNull(mask, "mask");
        PlanResult<S> plan = planShapeEdit(shape, mask, pattern, world, random, maxVolume);
        return applyPlan(plan, world, history, playerId, dimensionId);
    }

    public static <S> PlanResult<S> planShapeEdit(
            RegionShape shape,
            BlockMask<S> optionalMask,
            BlockPattern<S> pattern,
            BlockAccess<S> world,
            RandomGenerator random,
            long maxVolume
    ) {
        Objects.requireNonNull(shape, "shape");
        Objects.requireNonNull(pattern, "pattern");
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(random, "random");

        long estimated;
        try {
            estimated = shape.estimatedVolume();
        } catch (ArithmeticException overflow) {
            return new PlanResult<>(EditResult.volumeOverflowed(), List.of(), 0L);
        }
        if (estimated > maxVolume) {
            return new PlanResult<>(EditResult.volumeExceeded(estimated), List.of(), estimated);
        }

        List<Selection.Point> points;
        try {
            points = shape.points();
        } catch (ArithmeticException overflow) {
            return new PlanResult<>(EditResult.volumeOverflowed(), List.of(), 0L);
        }
        long volume = points.size();
        if (volume > maxVolume) {
            return new PlanResult<>(EditResult.volumeExceeded(volume), List.of(), volume);
        }

        int matchedCount = 0;
        List<BlockChange<S>> planned = new ArrayList<>();
        for (Selection.Point point : points) {
            if (!world.isAccessible(point)) {
                return new PlanResult<>(EditResult.inaccessible(point), List.of(), volume);
            }
            S current = world.getState(point);
            if (optionalMask != null && !optionalMask.matches(current)) {
                continue;
            }
            matchedCount++;
            if (!world.isSupportedSource(point, current)) {
                return new PlanResult<>(EditResult.unsupportedSource(point), List.of(), volume);
            }
            S target = Objects.requireNonNull(pattern.pick(point, random), "pattern returned null");
            if (!Objects.equals(current, target)) {
                planned.add(new BlockChange<>(point, current, target));
            }
        }

        if (matchedCount == 0) {
            return new PlanResult<>(EditResult.noMatch(volume), List.of(), volume);
        }
        if (planned.isEmpty()) {
            return new PlanResult<>(EditResult.noOp(volume), List.of(), volume);
        }
        return new PlanResult<>(null, List.copyOf(planned), volume);
    }

    // ---- Read-only queries: count & distr ----

    public static <S> EditResult<S> count(
            RegionShape shape,
            BlockMask<S> mask,
            BlockAccess<S> world,
            long maxVolume
    ) {
        Objects.requireNonNull(shape, "shape");
        Objects.requireNonNull(mask, "mask");
        Objects.requireNonNull(world, "world");

        long estimated;
        try {
            estimated = shape.estimatedVolume();
        } catch (ArithmeticException overflow) {
            return EditResult.volumeOverflowed();
        }
        if (estimated > maxVolume) {
            return EditResult.volumeExceeded(estimated);
        }
        List<Selection.Point> points = shape.points();
        long volume = points.size();
        if (volume > maxVolume) {
            return EditResult.volumeExceeded(volume);
        }
        int matched = 0;
        for (Selection.Point point : points) {
            if (!world.isAccessible(point)) {
                return EditResult.inaccessible(point);
            }
            if (mask.matches(world.getState(point))) {
                matched++;
            }
        }
        return EditResult.success(matched, volume);
    }

    public static <S> DistributionResult<S> distribution(
            RegionShape shape,
            BlockAccess<S> world,
            long maxVolume
    ) {
        Objects.requireNonNull(shape, "shape");
        Objects.requireNonNull(world, "world");

        long estimated;
        try {
            estimated = shape.estimatedVolume();
        } catch (ArithmeticException overflow) {
            return new DistributionResult<>(EditResult.volumeOverflowed(), 0L, List.of());
        }
        if (estimated > maxVolume) {
            return new DistributionResult<>(EditResult.volumeExceeded(estimated), 0L, List.of());
        }
        List<Selection.Point> points = shape.points();
        long volume = points.size();
        if (volume > maxVolume) {
            return new DistributionResult<>(EditResult.volumeExceeded(volume), 0L, List.of());
        }
        Map<S, Integer> counts = new LinkedHashMap<>();
        for (Selection.Point point : points) {
            if (!world.isAccessible(point)) {
                return new DistributionResult<>(EditResult.inaccessible(point), 0L, List.of());
            }
            S state = world.getState(point);
            counts.merge(state, 1, Integer::sum);
        }
        List<Map.Entry<S, Integer>> sorted = new ArrayList<>(counts.entrySet());
        sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        return new DistributionResult<>(null, volume, List.copyOf(sorted));
    }

    // ---- Copy, Cut & Paste ----

    public static <S> EditResult<S> copy(
            Selection selection,
            Selection.Point origin,
            BlockAccess<S> world,
            EditClipboard<S> clipboard,
            UUID playerId
    ) {
        return copy(selection, origin, world, clipboard, playerId, MAX_VOLUME);
    }

    public static <S> EditResult<S> copy(
            Selection selection,
            Selection.Point origin,
            BlockAccess<S> world,
            EditClipboard<S> clipboard,
            UUID playerId,
            long maxVolume
    ) {
        Objects.requireNonNull(selection, "selection");
        if (!selection.isComplete()) {
            return EditResult.incompleteSelection();
        }
        return copyShape(new CuboidShape(selection), origin, world, clipboard, playerId, maxVolume);
    }

    public static <S> EditResult<S> copyShape(
            RegionShape shape,
            Selection.Point origin,
            BlockAccess<S> world,
            EditClipboard<S> clipboard,
            UUID playerId,
            long maxVolume
    ) {
        Objects.requireNonNull(shape, "shape");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(clipboard, "clipboard");
        Objects.requireNonNull(playerId, "playerId");

        long estimated;
        try {
            estimated = shape.estimatedVolume();
        } catch (ArithmeticException overflow) {
            return EditResult.volumeOverflowed();
        }
        if (estimated > maxVolume) {
            return EditResult.volumeExceeded(estimated);
        }
        List<Selection.Point> points = shape.points();
        long volume = points.size();
        if (volume > maxVolume) {
            return EditResult.volumeExceeded(volume);
        }

        SelectionBounds bounds = shape.boundingBox();
        int sizeX = Math.toIntExact(bounds.sizeX());
        int sizeY = Math.toIntExact(bounds.sizeY());
        int sizeZ = Math.toIntExact(bounds.sizeZ());
        long minX = bounds.minX();
        long minY = bounds.minY();
        long minZ = bounds.minZ();

        List<ClipboardEntry.ClipboardBlock<S>> copied = new ArrayList<>(points.size());
        for (Selection.Point point : points) {
            if (!world.isAccessible(point)) {
                return EditResult.inaccessible(point);
            }
            S current = world.getState(point);
            if (!world.isSupportedSource(point, current)) {
                return EditResult.unsupportedSource(point);
            }
            copied.add(new ClipboardEntry.ClipboardBlock<>(
                    (int) ((long) point.x() - minX),
                    (int) ((long) point.y() - minY),
                    (int) ((long) point.z() - minZ),
                    current
            ));
        }

        long offsetX = minX - (long) origin.x();
        long offsetY = minY - (long) origin.y();
        long offsetZ = minZ - (long) origin.z();
        clipboard.set(playerId, new ClipboardEntry<>(offsetX, offsetY, offsetZ, sizeX, sizeY, sizeZ, copied, origin));
        return EditResult.success(copied.size(), volume);
    }

    public static <S> EditResult<S> cut(
            Selection selection,
            Selection.Point origin,
            S airState,
            BlockAccess<S> world,
            EditClipboard<S> clipboard,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId,
            long maxVolume
    ) {
        Objects.requireNonNull(selection, "selection");
        if (!selection.isComplete()) {
            return EditResult.incompleteSelection();
        }
        return cutShape(new CuboidShape(selection), origin, airState, world, clipboard, history, playerId, dimensionId, maxVolume);
    }

    public static <S> EditResult<S> cutShape(
            RegionShape shape,
            Selection.Point origin,
            S airState,
            BlockAccess<S> world,
            EditClipboard<S> clipboard,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId,
            long maxVolume
    ) {
        Objects.requireNonNull(shape, "shape");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(airState, "airState");
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(clipboard, "clipboard");
        Objects.requireNonNull(history, "history");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");

        long estimated;
        try {
            estimated = shape.estimatedVolume();
        } catch (ArithmeticException overflow) {
            return EditResult.volumeOverflowed();
        }
        if (estimated > maxVolume) {
            return EditResult.volumeExceeded(estimated);
        }
        List<Selection.Point> points = shape.points();
        long volume = points.size();
        if (volume > maxVolume) {
            return EditResult.volumeExceeded(volume);
        }

        SelectionBounds bounds = shape.boundingBox();
        int sizeX = Math.toIntExact(bounds.sizeX());
        int sizeY = Math.toIntExact(bounds.sizeY());
        int sizeZ = Math.toIntExact(bounds.sizeZ());
        long minX = bounds.minX();
        long minY = bounds.minY();
        long minZ = bounds.minZ();

        List<ClipboardEntry.ClipboardBlock<S>> copied = new ArrayList<>(points.size());
        List<BlockChange<S>> planned = new ArrayList<>();
        for (Selection.Point point : points) {
            if (!world.isAccessible(point)) {
                return EditResult.inaccessible(point);
            }
            S current = world.getState(point);
            if (!world.isSupportedSource(point, current)) {
                return EditResult.unsupportedSource(point);
            }
            copied.add(new ClipboardEntry.ClipboardBlock<>(
                    (int) ((long) point.x() - minX),
                    (int) ((long) point.y() - minY),
                    (int) ((long) point.z() - minZ),
                    current
            ));
            if (!Objects.equals(current, airState)) {
                planned.add(new BlockChange<>(point, current, airState));
            }
        }

        long offsetX = minX - (long) origin.x();
        long offsetY = minY - (long) origin.y();
        long offsetZ = minZ - (long) origin.z();
        ClipboardEntry<S> entry = new ClipboardEntry<>(offsetX, offsetY, offsetZ, sizeX, sizeY, sizeZ, copied, origin);

        if (planned.isEmpty()) {
            clipboard.set(playerId, entry);
            return EditResult.noOp(volume);
        }

        List<BlockChange<S>> immutableChanges = List.copyOf(planned);
        EditResult<S> applyResult = applyChanges(world, immutableChanges, volume);
        if (applyResult.status() == EditResult.Status.SUCCESS) {
            clipboard.set(playerId, entry);
            history.record(playerId, dimensionId, new EditHistoryEntry<>(immutableChanges));
        }
        return applyResult;
    }

    public static <S> EditResult<S> paste(
            Selection.Point pasteOrigin,
            BlockAccess<S> world,
            EditClipboard<S> clipboard,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId
    ) {
        return paste(pasteOrigin, PasteOptions.DEFAULT, state -> false, world, clipboard, history, playerId, dimensionId, MAX_VOLUME);
    }

    public static <S> EditResult<S> paste(
            Selection.Point pasteOrigin,
            PasteOptions options,
            Predicate<S> isAir,
            BlockAccess<S> world,
            EditClipboard<S> clipboard,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId,
            long maxVolume
    ) {
        PlanResult<S> plan = planPaste(pasteOrigin, options, isAir, world, clipboard, playerId, maxVolume);
        return applyPlan(plan, world, history, playerId, dimensionId);
    }

    public static <S> PlanResult<S> planPaste(
            Selection.Point pasteOrigin,
            PasteOptions options,
            Predicate<S> isAir,
            BlockAccess<S> world,
            EditClipboard<S> clipboard,
            UUID playerId,
            long maxVolume
    ) {
        Objects.requireNonNull(pasteOrigin, "pasteOrigin");
        Objects.requireNonNull(options, "options");
        Objects.requireNonNull(isAir, "isAir");
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(clipboard, "clipboard");
        Objects.requireNonNull(playerId, "playerId");

        Optional<ClipboardEntry<S>> entryOpt = clipboard.get(playerId);
        if (entryOpt.isEmpty()) {
            return new PlanResult<>(EditResult.noClipboard(), List.of(), 0L);
        }
        ClipboardEntry<S> entry = entryOpt.get();
        long volume = entry.volume();
        if (volume > maxVolume) {
            return new PlanResult<>(EditResult.volumeExceeded(volume), List.of(), volume);
        }

        Selection.Point effectiveOrigin = pasteOrigin;
        if (options.atCopyOrigin()) {
            if (entry.copyOrigin() == null) {
                return new PlanResult<>(EditResult.noCopyOrigin(), List.of(), volume);
            }
            effectiveOrigin = entry.copyOrigin();
        }

        long baseMinX = (long) effectiveOrigin.x() + entry.offsetX();
        long baseMinY = (long) effectiveOrigin.y() + entry.offsetY();
        long baseMinZ = (long) effectiveOrigin.z() + entry.offsetZ();

        List<BlockChange<S>> planned = new ArrayList<>();
        for (ClipboardEntry.ClipboardBlock<S> block : entry.blocks()) {
            if (options.ignoreAir() && isAir.test(block.state())) {
                continue;
            }
            long tx = baseMinX + block.dx();
            long ty = baseMinY + block.dy();
            long tz = baseMinZ + block.dz();
            if (tx < Integer.MIN_VALUE || tx > Integer.MAX_VALUE
                    || ty < Integer.MIN_VALUE || ty > Integer.MAX_VALUE
                    || tz < Integer.MIN_VALUE || tz > Integer.MAX_VALUE) {
                return new PlanResult<>(EditResult.inaccessible(new Selection.Point(
                        clampToInt(tx), clampToInt(ty), clampToInt(tz))), List.of(), volume);
            }
            Selection.Point target = new Selection.Point((int) tx, (int) ty, (int) tz);
            if (!world.isAccessible(target)) {
                return new PlanResult<>(EditResult.inaccessible(target), List.of(), volume);
            }
            S current = world.getState(target);
            if (!world.isSupportedSource(target, current)) {
                return new PlanResult<>(EditResult.unsupportedSource(target), List.of(), volume);
            }
            if (!Objects.equals(current, block.state())) {
                planned.add(new BlockChange<>(target, current, block.state()));
            }
        }

        if (planned.isEmpty()) {
            return new PlanResult<>(EditResult.noOp(volume), List.of(), volume);
        }
        return new PlanResult<>(null, List.copyOf(planned), volume);
    }

    // ---- Stack, Move, Overlay & Smooth ----

    public static <S> PlanResult<S> planStack(
            Selection selection,
            SelectionDirection direction,
            int count,
            BlockAccess<S> world,
            long maxVolume
    ) {
        Objects.requireNonNull(selection, "selection");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(world, "world");
        if (!selection.isComplete()) {
            return new PlanResult<>(EditResult.incompleteSelection(), List.of(), 0L);
        }
        if (count <= 0) {
            throw new IllegalArgumentException("Stack count must be positive: " + count);
        }
        long baseVol;
        long totalVol;
        try {
            baseVol = selection.volume();
            totalVol = Math.multiplyExact(baseVol, (long) count);
        } catch (ArithmeticException overflow) {
            return new PlanResult<>(EditResult.volumeOverflowed(), List.of(), 0L);
        }
        if (totalVol > maxVolume) {
            return new PlanResult<>(EditResult.volumeExceeded(totalVol), List.of(), totalVol);
        }

        SelectionBounds b = SelectionBounds.of(selection);
        long stepX = direction.dx() * b.sizeX();
        long stepY = direction.dy() * b.sizeY();
        long stepZ = direction.dz() * b.sizeZ();

        // Snapshot source blocks first
        List<Selection.Point> srcPoints = new ArrayList<>((int) baseVol);
        List<S> srcStates = new ArrayList<>((int) baseVol);
        for (long x = b.minX(); x < b.maxX(); x++) {
            for (long y = b.minY(); y < b.maxY(); y++) {
                for (long z = b.minZ(); z < b.maxZ(); z++) {
                    Selection.Point pt = new Selection.Point((int) x, (int) y, (int) z);
                    if (!world.isAccessible(pt)) {
                        return new PlanResult<>(EditResult.inaccessible(pt), List.of(), totalVol);
                    }
                    S st = world.getState(pt);
                    if (!world.isSupportedSource(pt, st)) {
                        return new PlanResult<>(EditResult.unsupportedSource(pt), List.of(), totalVol);
                    }
                    srcPoints.add(pt);
                    srcStates.add(st);
                }
            }
        }

        List<BlockChange<S>> planned = new ArrayList<>();
        for (int rep = 1; rep <= count; rep++) {
            long offX = stepX * rep;
            long offY = stepY * rep;
            long offZ = stepZ * rep;
            for (int i = 0; i < srcPoints.size(); i++) {
                Selection.Point sp = srcPoints.get(i);
                long tx = (long) sp.x() + offX;
                long ty = (long) sp.y() + offY;
                long tz = (long) sp.z() + offZ;
                if (tx < Integer.MIN_VALUE || tx > Integer.MAX_VALUE
                        || ty < Integer.MIN_VALUE || ty > Integer.MAX_VALUE
                        || tz < Integer.MIN_VALUE || tz > Integer.MAX_VALUE) {
                    return new PlanResult<>(EditResult.inaccessible(new Selection.Point(
                            clampToInt(tx), clampToInt(ty), clampToInt(tz))), List.of(), totalVol);
                }
                Selection.Point target = new Selection.Point((int) tx, (int) ty, (int) tz);
                if (!world.isAccessible(target)) {
                    return new PlanResult<>(EditResult.inaccessible(target), List.of(), totalVol);
                }
                S cur = world.getState(target);
                if (!world.isSupportedSource(target, cur)) {
                    return new PlanResult<>(EditResult.unsupportedSource(target), List.of(), totalVol);
                }
                S desired = srcStates.get(i);
                if (!Objects.equals(cur, desired)) {
                    planned.add(new BlockChange<>(target, cur, desired));
                }
            }
        }

        if (planned.isEmpty()) {
            return new PlanResult<>(EditResult.noOp(totalVol), List.of(), totalVol);
        }
        return new PlanResult<>(null, List.copyOf(planned), totalVol);
    }

    public static <S> EditResult<S> stack(
            Selection selection,
            SelectionDirection direction,
            int count,
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId,
            long maxVolume
    ) {
        return applyPlan(planStack(selection, direction, count, world, maxVolume), world, history, playerId, dimensionId);
    }

    public static <S> PlanResult<S> planMove(
            Selection selection,
            SelectionDirection direction,
            int distance,
            S airState,
            BlockAccess<S> world,
            long maxVolume
    ) {
        Objects.requireNonNull(selection, "selection");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(airState, "airState");
        Objects.requireNonNull(world, "world");
        if (!selection.isComplete()) {
            return new PlanResult<>(EditResult.incompleteSelection(), List.of(), 0L);
        }
        if (distance == 0) {
            return new PlanResult<>(EditResult.noOp(selection.volume()), List.of(), selection.volume());
        }
        long baseVol;
        try {
            baseVol = selection.volume();
        } catch (ArithmeticException overflow) {
            return new PlanResult<>(EditResult.volumeOverflowed(), List.of(), 0L);
        }
        if (baseVol > maxVolume) {
            return new PlanResult<>(EditResult.volumeExceeded(baseVol), List.of(), baseVol);
        }

        SelectionBounds b = SelectionBounds.of(selection);
        long offX = (long) direction.dx() * distance;
        long offY = (long) direction.dy() * distance;
        long offZ = (long) direction.dz() * distance;

        Map<Selection.Point, S> desiredMap = new LinkedHashMap<>();
        Map<Selection.Point, S> beforeMap = new LinkedHashMap<>();
        List<Selection.Point> srcOrder = new ArrayList<>((int) baseVol);

        for (long x = b.minX(); x < b.maxX(); x++) {
            for (long y = b.minY(); y < b.maxY(); y++) {
                for (long z = b.minZ(); z < b.maxZ(); z++) {
                    Selection.Point sp = new Selection.Point((int) x, (int) y, (int) z);
                    if (!world.isAccessible(sp)) {
                        return new PlanResult<>(EditResult.inaccessible(sp), List.of(), baseVol);
                    }
                    S st = world.getState(sp);
                    if (!world.isSupportedSource(sp, st)) {
                        return new PlanResult<>(EditResult.unsupportedSource(sp), List.of(), baseVol);
                    }
                    srcOrder.add(sp);
                    beforeMap.put(sp, st);
                    desiredMap.put(sp, airState);
                }
            }
        }

        for (Selection.Point sp : srcOrder) {
            long tx = (long) sp.x() + offX;
            long ty = (long) sp.y() + offY;
            long tz = (long) sp.z() + offZ;
            if (tx < Integer.MIN_VALUE || tx > Integer.MAX_VALUE
                    || ty < Integer.MIN_VALUE || ty > Integer.MAX_VALUE
                    || tz < Integer.MIN_VALUE || tz > Integer.MAX_VALUE) {
                return new PlanResult<>(EditResult.inaccessible(new Selection.Point(
                        clampToInt(tx), clampToInt(ty), clampToInt(tz))), List.of(), baseVol);
            }
            Selection.Point tp = new Selection.Point((int) tx, (int) ty, (int) tz);
            if (!beforeMap.containsKey(tp)) {
                if (!world.isAccessible(tp)) {
                    return new PlanResult<>(EditResult.inaccessible(tp), List.of(), baseVol);
                }
                S tcur = world.getState(tp);
                if (!world.isSupportedSource(tp, tcur)) {
                    return new PlanResult<>(EditResult.unsupportedSource(tp), List.of(), baseVol);
                }
                beforeMap.put(tp, tcur);
            }
            desiredMap.put(tp, beforeMap.get(sp));
        }

        List<BlockChange<S>> planned = new ArrayList<>();
        for (var entry : desiredMap.entrySet()) {
            Selection.Point pt = entry.getKey();
            S before = beforeMap.get(pt);
            S after = entry.getValue();
            if (!Objects.equals(before, after)) {
                planned.add(new BlockChange<>(pt, before, after));
            }
        }

        if (planned.isEmpty()) {
            return new PlanResult<>(EditResult.noOp(baseVol), List.of(), baseVol);
        }
        return new PlanResult<>(null, List.copyOf(planned), baseVol);
    }

    public static <S> EditResult<S> move(
            Selection selection,
            SelectionDirection direction,
            int distance,
            S airState,
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId,
            long maxVolume
    ) {
        return applyPlan(planMove(selection, direction, distance, airState, world, maxVolume), world, history, playerId, dimensionId);
    }

    public static <S> PlanResult<S> planOverlay(
            Selection selection,
            BlockPattern<S> pattern,
            Predicate<S> isAir,
            BlockAccess<S> world,
            RandomGenerator random,
            long maxVolume
    ) {
        Objects.requireNonNull(selection, "selection");
        Objects.requireNonNull(pattern, "pattern");
        Objects.requireNonNull(isAir, "isAir");
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(random, "random");
        if (!selection.isComplete()) {
            return new PlanResult<>(EditResult.incompleteSelection(), List.of(), 0L);
        }
        long vol;
        try {
            vol = selection.volume();
        } catch (ArithmeticException overflow) {
            return new PlanResult<>(EditResult.volumeOverflowed(), List.of(), 0L);
        }
        if (vol > maxVolume) {
            return new PlanResult<>(EditResult.volumeExceeded(vol), List.of(), vol);
        }

        SelectionBounds b = SelectionBounds.of(selection);
        List<BlockChange<S>> planned = new ArrayList<>();
        for (long x = b.minX(); x < b.maxX(); x++) {
            for (long z = b.minZ(); z < b.maxZ(); z++) {
                long topSolidY = Long.MIN_VALUE;
                for (long y = b.maxY() - 1L; y >= b.minY(); y--) {
                    Selection.Point pt = new Selection.Point((int) x, (int) y, (int) z);
                    if (!world.isAccessible(pt)) {
                        return new PlanResult<>(EditResult.inaccessible(pt), List.of(), vol);
                    }
                    if (!isAir.test(world.getState(pt))) {
                        topSolidY = y;
                        break;
                    }
                }
                if (topSolidY == Long.MIN_VALUE) {
                    continue;
                }
                long placeY = topSolidY + 1L;
                if (placeY > Integer.MAX_VALUE) {
                    continue;
                }
                Selection.Point above = new Selection.Point((int) x, (int) placeY, (int) z);
                if (!world.isAccessible(above)) {
                    return new PlanResult<>(EditResult.inaccessible(above), List.of(), vol);
                }
                S cur = world.getState(above);
                if (!isAir.test(cur)) {
                    continue;
                }
                if (!world.isSupportedSource(above, cur)) {
                    return new PlanResult<>(EditResult.unsupportedSource(above), List.of(), vol);
                }
                S target = Objects.requireNonNull(pattern.pick(above, random), "pattern returned null");
                if (!Objects.equals(cur, target)) {
                    planned.add(new BlockChange<>(above, cur, target));
                }
            }
        }
        if (planned.isEmpty()) {
            return new PlanResult<>(EditResult.noOp(vol), List.of(), vol);
        }
        return new PlanResult<>(null, List.copyOf(planned), vol);
    }

    public static <S> EditResult<S> overlay(
            Selection selection,
            BlockPattern<S> pattern,
            Predicate<S> isAir,
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId,
            RandomGenerator random,
            long maxVolume
    ) {
        return applyPlan(planOverlay(selection, pattern, isAir, world, random, maxVolume), world, history, playerId, dimensionId);
    }

    public static <S> PlanResult<S> planSmooth(
            SelectionBounds bounds,
            int iterations,
            Predicate<S> isAir,
            S airState,
            BlockAccess<S> world,
            long maxVolume
    ) {
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(isAir, "isAir");
        Objects.requireNonNull(airState, "airState");
        Objects.requireNonNull(world, "world");
        long vol;
        try {
            vol = Math.multiplyExact(Math.multiplyExact(bounds.sizeX(), bounds.sizeY()), bounds.sizeZ());
        } catch (ArithmeticException overflow) {
            return new PlanResult<>(EditResult.volumeOverflowed(), List.of(), 0L);
        }
        if (vol > maxVolume) {
            return new PlanResult<>(EditResult.volumeExceeded(vol), List.of(), vol);
        }

        int width = Math.toIntExact(bounds.sizeX());
        int depth = Math.toIntExact(bounds.sizeZ());
        int minY = Math.toIntExact(bounds.minY());
        int maxY = Math.toIntExact(bounds.maxY() - 1L);

        int[][] heights = new int[width][depth];
        @SuppressWarnings("unchecked")
        S[][] topBlocks = (S[][]) new Object[width][depth];

        for (int ix = 0; ix < width; ix++) {
            int wx = Math.toIntExact(bounds.minX() + ix);
            for (int iz = 0; iz < depth; iz++) {
                int wz = Math.toIntExact(bounds.minZ() + iz);
                heights[ix][iz] = Integer.MIN_VALUE;
                for (int wy = maxY; wy >= minY; wy--) {
                    Selection.Point pt = new Selection.Point(wx, wy, wz);
                    if (!world.isAccessible(pt)) {
                        return new PlanResult<>(EditResult.inaccessible(pt), List.of(), vol);
                    }
                    S st = world.getState(pt);
                    if (!isAir.test(st)) {
                        heights[ix][iz] = wy;
                        topBlocks[ix][iz] = st;
                        break;
                    }
                }
            }
        }

        int[][] smoothed = HeightMapSmoother.smooth(heights, iterations, minY, maxY);
        List<BlockChange<S>> planned = new ArrayList<>();
        for (int ix = 0; ix < width; ix++) {
            int wx = Math.toIntExact(bounds.minX() + ix);
            for (int iz = 0; iz < depth; iz++) {
                int wz = Math.toIntExact(bounds.minZ() + iz);
                int oldH = heights[ix][iz];
                int newH = smoothed[ix][iz];
                if (oldH == Integer.MIN_VALUE || oldH == newH) {
                    continue;
                }
                if (newH < oldH) {
                    for (int wy = oldH; wy > newH; wy--) {
                        Selection.Point pt = new Selection.Point(wx, wy, wz);
                        S cur = world.getState(pt);
                        if (!world.isSupportedSource(pt, cur)) {
                            return new PlanResult<>(EditResult.unsupportedSource(pt), List.of(), vol);
                        }
                        if (!Objects.equals(cur, airState)) {
                            planned.add(new BlockChange<>(pt, cur, airState));
                        }
                    }
                } else {
                    S fillBlock = topBlocks[ix][iz];
                    for (int wy = oldH + 1; wy <= newH; wy++) {
                        Selection.Point pt = new Selection.Point(wx, wy, wz);
                        S cur = world.getState(pt);
                        if (!world.isSupportedSource(pt, cur)) {
                            return new PlanResult<>(EditResult.unsupportedSource(pt), List.of(), vol);
                        }
                        if (!Objects.equals(cur, fillBlock)) {
                            planned.add(new BlockChange<>(pt, cur, fillBlock));
                        }
                    }
                }
            }
        }

        if (planned.isEmpty()) {
            return new PlanResult<>(EditResult.noOp(vol), List.of(), vol);
        }
        return new PlanResult<>(null, List.copyOf(planned), vol);
    }

    public static <S> EditResult<S> smooth(
            SelectionBounds bounds,
            int iterations,
            Predicate<S> isAir,
            S airState,
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId,
            long maxVolume
    ) {
        return applyPlan(planSmooth(bounds, iterations, isAir, airState, world, maxVolume), world, history, playerId, dimensionId);
    }

    // ---- Apply planned changes ----

    public static <S> EditResult<S> applyPlan(
            PlanResult<S> plan,
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId
    ) {
        Objects.requireNonNull(plan, "plan");
        if (plan.immediateResult() != null) {
            return plan.immediateResult();
        }
        List<BlockChange<S>> immutableChanges = List.copyOf(plan.plannedChanges());
        EditResult<S> applyResult = applyChanges(world, immutableChanges, plan.volume());
        if (applyResult.status() == EditResult.Status.SUCCESS) {
            history.record(playerId, dimensionId, new EditHistoryEntry<>(immutableChanges));
        }
        return applyResult;
    }

    private static int clampToInt(long value) {
        if (value < Integer.MIN_VALUE) {
            return Integer.MIN_VALUE;
        }
        if (value > Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return (int) value;
    }

    // ---- Undo & Redo ----

    public static <S> EditResult<S> undo(
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId
    ) {
        return replayHistoryEntry(world, history, playerId, dimensionId, true);
    }

    public static <S> EditResult<S> redo(
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId
    ) {
        return replayHistoryEntry(world, history, playerId, dimensionId, false);
    }

    private static <S> EditResult<S> replayHistoryEntry(
            BlockAccess<S> world,
            EditHistory<S> history,
            UUID playerId,
            String dimensionId,
            boolean undoDirection
    ) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(history, "history");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimensionId, "dimensionId");

        Optional<EditHistoryEntry<S>> entryOpt = undoDirection
                ? history.peekUndo(playerId, dimensionId)
                : history.peekRedo(playerId, dimensionId);
        if (entryOpt.isEmpty()) {
            return EditResult.noHistory();
        }

        List<BlockChange<S>> recorded = entryOpt.get().changes();
        for (BlockChange<S> change : recorded) {
            if (!world.isAccessible(change.point())) {
                return EditResult.inaccessible(change.point());
            }
        }

        Selection.Point firstConflict = null;
        int conflictCount = 0;
        for (BlockChange<S> change : recorded) {
            S current = world.getState(change.point());
            S expected = undoDirection ? change.after() : change.before();
            if (!Objects.equals(current, expected) || !world.isSupportedSource(change.point(), current)) {
                if (firstConflict == null) {
                    firstConflict = change.point();
                }
                conflictCount++;
            }
        }
        if (conflictCount > 0) {
            return EditResult.conflict(firstConflict, conflictCount);
        }

        List<BlockChange<S>> changesToApply;
        if (undoDirection) {
            List<BlockChange<S>> reverseChanges = new ArrayList<>(recorded.size());
            for (int i = recorded.size() - 1; i >= 0; i--) {
                reverseChanges.add(recorded.get(i).reversed());
            }
            changesToApply = List.copyOf(reverseChanges);
        } else {
            changesToApply = recorded;
        }

        EditResult<S> applyResult = applyChanges(world, changesToApply, changesToApply.size());
        if (applyResult.status() == EditResult.Status.SUCCESS) {
            if (undoDirection) {
                history.moveTopUndoToRedo(playerId, dimensionId);
            } else {
                history.moveTopRedoToUndo(playerId, dimensionId);
            }
        }
        return applyResult;
    }

    private static <S> EditResult<S> applyChanges(
            BlockAccess<S> world,
            List<BlockChange<S>> changes,
            long totalVolume
    ) {
        for (int i = 0; i < changes.size(); i++) {
            BlockChange<S> change = changes.get(i);
            if (!tryWrite(world, change.point(), change.after()) || !matches(world, change.point(), change.after())) {
                int rollbackFailures = rollback(world, changes, i);
                if (rollbackFailures == 0) {
                    return EditResult.writeFailedRolledBack(change.point());
                }
                return EditResult.writeFailedRollbackIncomplete(change.point(), rollbackFailures);
            }
        }
        return EditResult.success(changes.size(), totalVolume);
    }

    private static <S> int rollback(BlockAccess<S> world, List<BlockChange<S>> changes, int lastAttempted) {
        int failures = 0;
        for (int i = lastAttempted; i >= 0; i--) {
            BlockChange<S> change = changes.get(i);
            if (matches(world, change.point(), change.before())) {
                continue;
            }
            tryWrite(world, change.point(), change.before());
            if (!matches(world, change.point(), change.before())) {
                failures++;
            }
        }
        return failures;
    }

    private static <S> boolean tryWrite(BlockAccess<S> world, Selection.Point point, S state) {
        try {
            return world.setState(point, state);
        } catch (RuntimeException writeFailure) {
            return false;
        }
    }

    private static <S> boolean matches(BlockAccess<S> world, Selection.Point point, S state) {
        try {
            return Objects.equals(world.getState(point), state);
        } catch (RuntimeException readFailure) {
            return false;
        }
    }
}
