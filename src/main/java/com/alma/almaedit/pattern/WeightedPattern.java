package com.alma.almaedit.pattern;

import com.alma.almaedit.selection.Selection;

import java.util.List;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * Weighted random block pattern with normalized cumulative probabilities.
 */
public final class WeightedPattern<S> implements BlockPattern<S> {
    public record Entry<S>(double weight, S state) {
        public Entry {
            if (!Double.isFinite(weight) || weight <= 0.0) {
                throw new IllegalArgumentException("Pattern weight must be finite and positive: " + weight);
            }
            Objects.requireNonNull(state, "state");
        }
    }

    private final List<Entry<S>> entries;
    private final double[] cumulative;
    private final double totalWeight;

    public WeightedPattern(List<Entry<S>> entries) {
        Objects.requireNonNull(entries, "entries");
        if (entries.isEmpty()) {
            throw new IllegalArgumentException("WeightedPattern requires at least one entry");
        }
        this.entries = List.copyOf(entries);
        this.cumulative = new double[this.entries.size()];
        double sum = 0.0;
        for (int i = 0; i < this.entries.size(); i++) {
            sum += this.entries.get(i).weight();
            this.cumulative[i] = sum;
        }
        if (!Double.isFinite(sum) || sum <= 0.0) {
            throw new IllegalArgumentException("Total weight must be finite and positive");
        }
        this.totalWeight = sum;
    }

    public List<Entry<S>> entries() {
        return entries;
    }

    public double totalWeight() {
        return totalWeight;
    }

    @Override
    public S pick(Selection.Point point, RandomGenerator random) {
        if (entries.size() == 1) {
            return entries.getFirst().state();
        }
        double roll = random.nextDouble() * totalWeight;
        for (int i = 0; i < cumulative.length; i++) {
            if (roll < cumulative[i]) {
                return entries.get(i).state();
            }
        }
        return entries.getLast().state();
    }
}
