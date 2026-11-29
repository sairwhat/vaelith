package io.github.sairwhat.vaelith.core.scheduler;

import org.bukkit.Location;
import org.bukkit.entity.Entity;

import java.time.Duration;
import java.util.function.Consumer;

/**
 * One-shot scheduling entry point for code that may touch platform state.
 * Entity callbacks run on the entity's owning region; region callbacks run for the
 * location's chunk; global callbacks run on Paper/Folia's global region; async callbacks
 * run outside tick processing and must not access Bukkit state. Entity, region, and
 * global callbacks run on tick threads and must not block; use async work for blocking
 * operations and explicitly schedule any later Bukkit access back to its owner.
 */
public interface VaelithScheduler extends AutoCloseable {
    /**
     * Schedules work that may access {@code entity}. The retirement callback is invoked
     * instead if the native entity scheduler retires before the task runs. That callback
     * runs in critical scheduler code: it must be short, non-blocking, and must not access
     * the entity or other Bukkit state.
     */
    TaskHandle scheduleEntity(
            Entity entity,
            long delayTicks,
            Consumer<? super Entity> action,
            Runnable retired
    );

    /** Schedules work for the region owning the location's chunk; it is not an entity scheduler. */
    TaskHandle scheduleRegion(Location location, long delayTicks, Runnable action);

    /** Schedules work on the global region. Do not use it for entity or location-owned state. */
    TaskHandle scheduleGlobal(long delayTicks, Runnable action);

    /** Schedules non-Bukkit work outside tick processing. */
    TaskHandle scheduleAsync(Duration delay, Runnable action);

    /**
     * Rejects new tasks and cancels queued work without blocking the calling thread.
     * A callback already running is not forcibly interrupted and must remain short and
     * safe if shutdown begins concurrently.
     */
    @Override
    void close();
}
