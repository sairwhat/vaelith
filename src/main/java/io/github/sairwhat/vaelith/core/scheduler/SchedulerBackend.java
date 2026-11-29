package io.github.sairwhat.vaelith.core.scheduler;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;

import java.util.concurrent.TimeUnit;

interface SchedulerBackend {
    PlatformTask scheduleEntity(Entity entity, long delayTicks, Runnable action, Runnable retired);

    PlatformTask scheduleRegion(World world, int chunkX, int chunkZ, long delayTicks, Runnable action);

    PlatformTask scheduleGlobal(long delayTicks, Runnable action);

    PlatformTask scheduleAsync(long delay, TimeUnit unit, Runnable action);

    @FunctionalInterface
    interface PlatformTask {
        void cancel();
    }
}
