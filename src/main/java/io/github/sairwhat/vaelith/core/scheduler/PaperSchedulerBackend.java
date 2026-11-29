package io.github.sairwhat.vaelith.core.scheduler;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.util.Objects;
import java.util.concurrent.TimeUnit;

final class PaperSchedulerBackend implements SchedulerBackend {
    private final Plugin plugin;
    private final Server server;

    PaperSchedulerBackend(Plugin plugin, Server server) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.server = Objects.requireNonNull(server, "server");
    }

    @Override
    public PlatformTask scheduleEntity(Entity entity, long delayTicks, Runnable action, Runnable retired) {
        var scheduler = entity.getScheduler();
        ScheduledTask task = delayTicks == 0
                ? scheduler.run(plugin, ignored -> action.run(), retired)
                : scheduler.runDelayed(plugin, ignored -> action.run(), retired, delayTicks);
        return task == null ? null : wrap(task);
    }

    @Override
    public PlatformTask scheduleRegion(
            World world,
            int chunkX,
            int chunkZ,
            long delayTicks,
            Runnable action
    ) {
        ScheduledTask task = delayTicks == 0
                ? server.getRegionScheduler().run(plugin, world, chunkX, chunkZ, ignored -> action.run())
                : server.getRegionScheduler().runDelayed(
                        plugin, world, chunkX, chunkZ, ignored -> action.run(), delayTicks
                );
        return wrap(task);
    }

    @Override
    public PlatformTask scheduleGlobal(long delayTicks, Runnable action) {
        ScheduledTask task = delayTicks == 0
                ? server.getGlobalRegionScheduler().run(plugin, ignored -> action.run())
                : server.getGlobalRegionScheduler().runDelayed(
                        plugin, ignored -> action.run(), delayTicks
                );
        return wrap(task);
    }

    @Override
    public PlatformTask scheduleAsync(long delay, TimeUnit unit, Runnable action) {
        ScheduledTask task = delay == 0
                ? server.getAsyncScheduler().runNow(plugin, ignored -> action.run())
                : server.getAsyncScheduler().runDelayed(plugin, ignored -> action.run(), delay, unit);
        return wrap(task);
    }

    private PlatformTask wrap(ScheduledTask task) {
        Objects.requireNonNull(task, "platform scheduler returned a null task");
        return task::cancel;
    }
}
