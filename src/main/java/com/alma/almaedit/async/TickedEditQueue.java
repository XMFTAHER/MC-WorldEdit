package com.alma.almaedit.async;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Per-server queue maintaining at most one active chunked {@link EditJob} per player.
 */
public final class TickedEditQueue<S> {
    private final Map<UUID, EditJob<S>> activeJobs = new ConcurrentHashMap<>();

    public boolean hasActiveJob(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return activeJobs.containsKey(playerId);
    }

    public int activeCount() {
        return activeJobs.size();
    }

    /**
     * Submits a job for {@code job.playerId()}. Returns {@code false} if the player already has an active job.
     */
    public boolean submit(EditJob<S> job) {
        Objects.requireNonNull(job, "job");
        return activeJobs.putIfAbsent(job.playerId(), job) == null;
    }

    /**
     * Advances every active job by up to {@code blocksPerTick} blocks.
     * Invokes {@code onProgress} for still-running jobs and returns all completions from this tick.
     */
    public List<EditJob.Completion<S>> tick(
            int blocksPerTick,
            BiConsumer<EditJob<S>, EditJob.Progress> onProgress
    ) {
        if (blocksPerTick <= 0) {
            throw new IllegalArgumentException("blocksPerTick must be positive: " + blocksPerTick);
        }
        List<EditJob.Completion<S>> completions = new ArrayList<>();
        for (var entry : activeJobs.entrySet()) {
            EditJob<S> job = entry.getValue();
            EditJob.Completion<S> completion = job.step(blocksPerTick);
            if (completion != null) {
                activeJobs.remove(entry.getKey(), job);
                completions.add(completion);
            } else if (onProgress != null) {
                onProgress.accept(job, job.progress());
            }
        }
        return completions;
    }

    /**
     * Cancels and rolls back a player's active job, if any.
     */
    public Optional<EditJob.Completion<S>> cancel(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        EditJob<S> job = activeJobs.remove(playerId);
        if (job == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(job.cancel());
    }

    public void removePlayer(UUID playerId) {
        cancel(playerId);
    }

    public void clear() {
        for (UUID playerId : List.copyOf(activeJobs.keySet())) {
            cancel(playerId);
        }
        activeJobs.clear();
    }
}
