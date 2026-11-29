package io.github.sairwhat.vaelith.core.scheduler;

import io.github.sairwhat.vaelith.core.config.CoreConfiguration;
import io.github.sairwhat.vaelith.core.logging.VaelithLogger;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.Server;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;

public final class PaperVaelithScheduler implements VaelithScheduler {
    private final Object lock = new Object();
    private final SchedulerBackend backend;
    private final CoreConfiguration configuration;
    private final VaelithLogger logger;
    private final Set<ManagedTask> pending = new HashSet<>();
    private boolean accepting = true;
    private int pendingAsync;

    public PaperVaelithScheduler(
            Plugin plugin,
            Server server,
            CoreConfiguration configuration,
            VaelithLogger logger
    ) {
        this(new PaperSchedulerBackend(plugin, server), configuration, logger);
    }

    PaperVaelithScheduler(
            SchedulerBackend backend,
            CoreConfiguration configuration,
            VaelithLogger logger
    ) {
        this.backend = Objects.requireNonNull(backend, "backend");
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    @Override
    public TaskHandle scheduleEntity(
            Entity entity,
            long delayTicks,
            Consumer<? super Entity> action,
            Runnable retired
    ) {
        Objects.requireNonNull(entity, "entity");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(retired, "retired");
        validateTicks(delayTicks);
        return submit(TaskContext.ENTITY, false, task ->
                backend.scheduleEntity(entity, delayTicks, () -> task.execute(() -> action.accept(entity)),
                        () -> task.retire(retired)), retired);
    }

    @Override
    public TaskHandle scheduleRegion(Location location, long delayTicks, Runnable action) {
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(action, "action");
        validateTicks(delayTicks);
        World world = Objects.requireNonNull(location.getWorld(), "location must have a world");
        int blockX = checkedBlockCoordinate(location.getX(), "x");
        int blockZ = checkedBlockCoordinate(location.getZ(), "z");
        int chunkX = blockX >> 4;
        int chunkZ = blockZ >> 4;
        return submit(TaskContext.REGION, false, task ->
                backend.scheduleRegion(world, chunkX, chunkZ, delayTicks, () -> task.execute(action)), null);
    }

    @Override
    public TaskHandle scheduleGlobal(long delayTicks, Runnable action) {
        Objects.requireNonNull(action, "action");
        validateTicks(delayTicks);
        return submit(TaskContext.GLOBAL, false, task ->
                backend.scheduleGlobal(delayTicks, () -> task.execute(action)), null);
    }

    @Override
    public TaskHandle scheduleAsync(Duration delay, Runnable action) {
        Objects.requireNonNull(delay, "delay");
        Objects.requireNonNull(action, "action");
        if (delay.isNegative()) {
            throw new IllegalArgumentException("delay must not be negative");
        }
        long delayNanos;
        try {
            delayNanos = delay.toNanos();
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("delay is too large", overflow);
        }
        return submit(TaskContext.ASYNC, true, task ->
                backend.scheduleAsync(delayNanos, TimeUnit.NANOSECONDS, () -> task.execute(action)), null);
    }

    @Override
    public void close() {
        ArrayList<ManagedTask> tasks;
        synchronized (lock) {
            if (!accepting) {
                return;
            }
            accepting = false;
            tasks = new ArrayList<>(pending);
        }
        int cancelled = 0;
        for (ManagedTask task : tasks) {
            if (task.cancel()) {
                cancelled++;
            }
        }
        logger.info("Stopped accepting work; cancelled " + cancelled
                + " queued tasks. Callbacks already running are not interrupted.");
    }

    int pendingTaskCount() {
        synchronized (lock) {
            return pending.size();
        }
    }

    private TaskHandle submit(
            TaskContext context,
            boolean asynchronous,
            Function<ManagedTask, SchedulerBackend.PlatformTask> registration,
            Runnable retired
    ) {
        ManagedTask task;
        synchronized (lock) {
            if (!accepting) {
                throw new RejectedExecutionException("VaelithScheduler is shutting down");
            }
            if (pending.size() >= configuration.maxPendingTasks()) {
                throw new RejectedExecutionException("VaelithScheduler pending-task limit reached");
            }
            if (asynchronous && pendingAsync >= configuration.maxPendingAsyncTasks()) {
                throw new RejectedExecutionException("VaelithScheduler async-task limit reached");
            }
            task = new ManagedTask(context, asynchronous);
            pending.add(task);
            if (asynchronous) {
                pendingAsync++;
            }
        }

        try {
            SchedulerBackend.PlatformTask nativeTask = registration.apply(task);
            if (nativeTask == null) {
                if (context != TaskContext.ENTITY) {
                    throw new IllegalStateException("Platform scheduler rejected a non-entity task");
                }
                task.retire(retired);
            } else {
                task.attach(nativeTask);
            }
            return task;
        } catch (RuntimeException | Error failure) {
            task.failSubmission();
            if (failure instanceof Error error) {
                throw error;
            }
            throw new SchedulerException("Unable to schedule " + context + " work", failure);
        }
    }

    private static void validateTicks(long delayTicks) {
        if (delayTicks < 0) {
            throw new IllegalArgumentException("delayTicks must not be negative");
        }
    }

    private static int checkedBlockCoordinate(double coordinate, String axis) {
        if (!Double.isFinite(coordinate) || coordinate < Integer.MIN_VALUE || coordinate > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("location " + axis + " coordinate is outside the supported range");
        }
        return (int) Math.floor(coordinate);
    }

    private enum TaskContext {
        ENTITY,
        REGION,
        GLOBAL,
        ASYNC
    }

    private enum TaskState {
        QUEUED,
        RUNNING,
        COMPLETED,
        CANCELLED
    }

    private final class ManagedTask implements TaskHandle {
        private final TaskContext context;
        private final boolean asynchronous;
        private TaskState state = TaskState.QUEUED;
        private SchedulerBackend.PlatformTask nativeTask;

        private ManagedTask(TaskContext context, boolean asynchronous) {
            this.context = context;
            this.asynchronous = asynchronous;
        }

        private void attach(SchedulerBackend.PlatformTask attached) {
            boolean cancelImmediately;
            synchronized (lock) {
                cancelImmediately = state != TaskState.QUEUED;
                if (!cancelImmediately) {
                    nativeTask = attached;
                }
            }
            if (cancelImmediately) {
                cancelNative(attached);
            }
        }

        private void execute(Runnable action) {
            synchronized (lock) {
                if (!accepting || state != TaskState.QUEUED) {
                    return;
                }
                state = TaskState.RUNNING;
                nativeTask = null;
            }
            try {
                action.run();
            } catch (RuntimeException failure) {
                logger.error("Scheduled " + context + " callback failed.", failure);
            } finally {
                complete(TaskState.COMPLETED);
            }
        }

        private void retire(Runnable retired) {
            synchronized (lock) {
                if (state != TaskState.QUEUED) {
                    return;
                }
                state = TaskState.COMPLETED;
                nativeTask = null;
                release();
            }
            try {
                retired.run();
            } catch (RuntimeException failure) {
                logger.error("Entity retirement callback failed.", failure);
            }
        }

        private void failSubmission() {
            synchronized (lock) {
                if (state == TaskState.QUEUED) {
                    state = TaskState.CANCELLED;
                    nativeTask = null;
                    release();
                }
            }
        }

        private void complete(TaskState terminalState) {
            synchronized (lock) {
                if (state == TaskState.RUNNING) {
                    state = terminalState;
                    nativeTask = null;
                    release();
                }
            }
        }

        private void release() {
            pending.remove(this);
            if (asynchronous) {
                pendingAsync--;
            }
        }

        @Override
        public boolean cancel() {
            SchedulerBackend.PlatformTask taskToCancel;
            synchronized (lock) {
                if (state != TaskState.QUEUED) {
                    return false;
                }
                state = TaskState.CANCELLED;
                taskToCancel = nativeTask;
                nativeTask = null;
                release();
            }
            if (taskToCancel != null) {
                cancelNative(taskToCancel);
            }
            return true;
        }

        @Override
        public boolean isCancelled() {
            synchronized (lock) {
                return state == TaskState.CANCELLED;
            }
        }

        @Override
        public boolean isDone() {
            synchronized (lock) {
                return state == TaskState.COMPLETED || state == TaskState.CANCELLED;
            }
        }

        private void cancelNative(SchedulerBackend.PlatformTask task) {
            try {
                task.cancel();
            } catch (RuntimeException failure) {
                logger.error("Native scheduler cancellation failed for " + context + " work.", failure);
            }
        }
    }
}
