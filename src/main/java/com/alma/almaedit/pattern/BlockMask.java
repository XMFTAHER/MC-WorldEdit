package com.alma.almaedit.pattern;

import java.util.List;
import java.util.Objects;

/**
 * Pure-Java predicate matching source block states for {@code //replace} and {@code //count}.
 */
@FunctionalInterface
public interface BlockMask<S> {
    boolean matches(S state);

    static <S> BlockMask<S> all() {
        return state -> true;
    }

    static <S> BlockMask<S> exact(S expected) {
        Objects.requireNonNull(expected, "expected");
        return state -> Objects.equals(state, expected);
    }

    static <S> BlockMask<S> negated(BlockMask<S> inner) {
        Objects.requireNonNull(inner, "inner");
        return state -> !inner.matches(state);
    }

    /**
     * Combines positive (OR) and negated (AND NOT) masks:
     * - If only negated terms exist: matches when NONE of the negated masks match.
     * - If positive terms exist: matches when AT LEAST ONE positive mask matches AND NONE of the negated masks match.
     */
    static <S> BlockMask<S> composite(List<BlockMask<S>> positive, List<BlockMask<S>> excluded) {
        List<BlockMask<S>> pos = List.copyOf(positive);
        List<BlockMask<S>> neg = List.copyOf(excluded);
        if (pos.isEmpty() && neg.isEmpty()) {
            throw new IllegalArgumentException("Composite mask requires at least one term");
        }
        return state -> {
            if (!pos.isEmpty()) {
                boolean anyPos = false;
                for (BlockMask<S> mask : pos) {
                    if (mask.matches(state)) {
                        anyPos = true;
                        break;
                    }
                }
                if (!anyPos) {
                    return false;
                }
            }
            for (BlockMask<S> mask : neg) {
                if (mask.matches(state)) {
                    return false;
                }
            }
            return true;
        };
    }
}
