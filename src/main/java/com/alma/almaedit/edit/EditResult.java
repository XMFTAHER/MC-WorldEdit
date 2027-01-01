package com.alma.almaedit.edit;

import com.alma.almaedit.selection.Selection;

import java.util.Objects;

public record EditResult<S>(
        Status status,
        int changedCount,
        long selectionVolume,
        boolean volumeOverflow,
        Selection.Point failedPoint,
        int conflictCount,
        int rollbackFailures
) {
    public enum Status {
        SUCCESS,
        NO_OP,
        NO_MATCH,
        NO_HISTORY,
        NO_CLIPBOARD,
        NO_COPY_ORIGIN,
        INCOMPLETE_SELECTION,
        VOLUME_EXCEEDED,
        INACCESSIBLE,
        UNSUPPORTED_SOURCE,
        CONFLICT,
        WRITE_FAILED_ROLLED_BACK,
        WRITE_FAILED_ROLLBACK_INCOMPLETE,
        QUEUED,
        JOB_IN_PROGRESS
    }

    public EditResult {
        Objects.requireNonNull(status, "status");
    }

    public static <S> EditResult<S> success(int changedCount, long selectionVolume) {
        return new EditResult<>(Status.SUCCESS, changedCount, selectionVolume, false, null, 0, 0);
    }

    public static <S> EditResult<S> noOp(long selectionVolume) {
        return new EditResult<>(Status.NO_OP, 0, selectionVolume, false, null, 0, 0);
    }

    public static <S> EditResult<S> noMatch(long selectionVolume) {
        return new EditResult<>(Status.NO_MATCH, 0, selectionVolume, false, null, 0, 0);
    }

    public static <S> EditResult<S> noHistory() {
        return new EditResult<>(Status.NO_HISTORY, 0, 0L, false, null, 0, 0);
    }

    public static <S> EditResult<S> noClipboard() {
        return new EditResult<>(Status.NO_CLIPBOARD, 0, 0L, false, null, 0, 0);
    }

    public static <S> EditResult<S> noCopyOrigin() {
        return new EditResult<>(Status.NO_COPY_ORIGIN, 0, 0L, false, null, 0, 0);
    }

    public static <S> EditResult<S> incompleteSelection() {
        return new EditResult<>(Status.INCOMPLETE_SELECTION, 0, 0L, false, null, 0, 0);
    }

    public static <S> EditResult<S> volumeExceeded(long volume) {
        return new EditResult<>(Status.VOLUME_EXCEEDED, 0, volume, false, null, 0, 0);
    }

    public static <S> EditResult<S> volumeOverflowed() {
        return new EditResult<>(Status.VOLUME_EXCEEDED, 0, 0L, true, null, 0, 0);
    }

    public static <S> EditResult<S> inaccessible(Selection.Point point) {
        return new EditResult<>(Status.INACCESSIBLE, 0, 0L, false, Objects.requireNonNull(point, "point"), 0, 0);
    }

    public static <S> EditResult<S> unsupportedSource(Selection.Point point) {
        return new EditResult<>(Status.UNSUPPORTED_SOURCE, 0, 0L, false, Objects.requireNonNull(point, "point"), 0, 0);
    }

    public static <S> EditResult<S> conflict(Selection.Point firstPoint, int conflictCount) {
        return new EditResult<>(Status.CONFLICT, 0, 0L, false, Objects.requireNonNull(firstPoint, "firstPoint"), conflictCount, 0);
    }

    public static <S> EditResult<S> writeFailedRolledBack(Selection.Point failedPoint) {
        return new EditResult<>(Status.WRITE_FAILED_ROLLED_BACK, 0, 0L, false, Objects.requireNonNull(failedPoint, "failedPoint"), 0, 0);
    }

    public static <S> EditResult<S> writeFailedRollbackIncomplete(Selection.Point failedPoint, int rollbackFailures) {
        return new EditResult<>(Status.WRITE_FAILED_ROLLBACK_INCOMPLETE, 0, 0L, false,
                Objects.requireNonNull(failedPoint, "failedPoint"), 0, rollbackFailures);
    }

    public static <S> EditResult<S> queued(int plannedCount, long selectionVolume) {
        return new EditResult<>(Status.QUEUED, plannedCount, selectionVolume, false, null, 0, 0);
    }

    public static <S> EditResult<S> jobInProgress() {
        return new EditResult<>(Status.JOB_IN_PROGRESS, 0, 0L, false, null, 0, 0);
    }
}
