package com.alma.almaedit.pattern;

import com.alma.almaedit.selection.Selection;

import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * Pure-Java strategy selecting a target block state at each edited point.
 */
@FunctionalInterface
public interface BlockPattern<S> {
    S pick(Selection.Point point, RandomGenerator random);

    static <S> BlockPattern<S> single(S state) {
        Objects.requireNonNull(state, "state");
        return (point, random) -> state;
    }
}
