package io.github.sairwhat.vaelith.core.scheduler;

import io.github.sairwhat.vaelith.core.config.CoreConfiguration;
import io.github.sairwhat.vaelith.core.logging.VaelithLogger;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaperVaelithSchedulerTest {
    @Test
    void dispatchesEachContextToItsNativeBackendAndCompletesHandles() {
        FakeBackend backend = new FakeBackend();
        PaperVaelithScheduler scheduler = scheduler(backend, 20, 10);
        Entity entity = proxy(Entity.class);
        World world = proxy(World.class);
        AtomicBoolean entityRan = new AtomicBoolean();
        AtomicBoolean regionRan = new AtomicBoolean();
        AtomicBoolean globalRan = new AtomicBoolean();
        AtomicBoolean asyncRan = new AtomicBoolean();

        TaskHandle entityTask = scheduler.scheduleEntity(
                entity, 2, actual -> {
                    assertSame(entity, actual);
                    entityRan.set(true);
                }, () -> {
                    throw new AssertionError("entity should not retire");
                }
        );
        scheduler.scheduleRegion(new Location(world, 32.25, 64, -17.0), 3, () -> regionRan.set(true));
        scheduler.scheduleGlobal(4, () -> globalRan.set(true));
        scheduler.scheduleAsync(Duration.ofNanos(25), () -> asyncRan.set(true));

        assertEquals(List.of("ENTITY", "REGION", "GLOBAL", "ASYNC"),
                backend.tasks.stream().map(task -> task.context).toList());
        assertEquals(2, backend.lastRegion.chunkX);
        assertEquals(-2, backend.lastRegion.chunkZ);
        assertEquals(25, backend.lastAsyncDelay);
        assertEquals(TimeUnit.NANOSECONDS, backend.lastAsyncUnit);

        backend.tasks.forEach(RecordedTask::fire);

        assertTrue(entityRan.get());
        assertTrue(regionRan.get());
        assertTrue(globalRan.get());
        assertTrue(asyncRan.get());
        assertTrue(entityTask.isDone());
        assertFalse(entityTask.isCancelled());
        assertEquals(0, scheduler.pendingTaskCount());
        scheduler.close();
    }

    @Test
    void cancellationSuppressesCallbacksAndShutdownCancelsAllPendingWork() {
        FakeBackend backend = new FakeBackend();
        PaperVaelithScheduler scheduler = scheduler(backend, 10, 10);
        AtomicInteger ran = new AtomicInteger();
        TaskHandle first = scheduler.scheduleGlobal(20, ran::incrementAndGet);
        TaskHandle second = scheduler.scheduleAsync(Duration.ofSeconds(1), ran::incrementAndGet);

        assertTrue(first.cancel());
        assertFalse(first.cancel());
        assertTrue(backend.tasks.getFirst().cancelled);
        scheduler.close();

        backend.tasks.forEach(RecordedTask::fire);
        assertTrue(first.isCancelled());
        assertTrue(second.isCancelled());
        assertEquals(0, ran.get());
        assertEquals(0, scheduler.pendingTaskCount());
        assertThrows(RejectedExecutionException.class, () -> scheduler.scheduleGlobal(0, () -> {
        }));
    }

    @Test
    void enforcesTotalAndAsyncQueueBounds() {
        FakeBackend backend = new FakeBackend();
        PaperVaelithScheduler scheduler = scheduler(backend, 2, 1);
        scheduler.scheduleAsync(Duration.ZERO, () -> {
        });

        assertThrows(RejectedExecutionException.class,
                () -> scheduler.scheduleAsync(Duration.ZERO, () -> {
                }));
        scheduler.scheduleGlobal(0, () -> {
        });
        assertThrows(RejectedExecutionException.class,
                () -> scheduler.scheduleGlobal(0, () -> {
                }));

        scheduler.close();
        assertEquals(0, scheduler.pendingTaskCount());
    }

    @Test
    void concurrentSubmissionsCannotExceedTheConfiguredPendingLimit() throws Exception {
        FakeBackend backend = new FakeBackend();
        PaperVaelithScheduler scheduler = scheduler(backend, 3, 3);
        int submitters = 16;
        CountDownLatch ready = new CountDownLatch(8);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(8);
        try {
            List<Future<Boolean>> submissions = new ArrayList<>();
            for (int index = 0; index < submitters; index++) {
                submissions.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        scheduler.scheduleGlobal(20, () -> {
                        });
                        return true;
                    } catch (RejectedExecutionException rejected) {
                        return false;
                    }
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            int accepted = 0;
            for (Future<Boolean> submission : submissions) {
                if (submission.get(5, TimeUnit.SECONDS)) {
                    accepted++;
                }
            }

            assertEquals(3, accepted);
            assertEquals(3, scheduler.pendingTaskCount());
        } finally {
            start.countDown();
            executor.shutdownNow();
            scheduler.close();
        }
    }

    @Test
    void shutdownDoesNotBlockOnOrPretendToCancelAnAlreadyRunningCallback() throws Exception {
        FakeBackend backend = new FakeBackend();
        PaperVaelithScheduler scheduler = scheduler(backend, 10, 10);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        TaskHandle handle = scheduler.scheduleGlobal(0, () -> {
            started.countDown();
            try {
                release.await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("test callback interrupted", interrupted);
            }
        });
        try {
            Future<?> callback = executor.submit(backend.tasks.getFirst()::fire);
            assertTrue(started.await(5, TimeUnit.SECONDS));

            scheduler.close();

            assertFalse(handle.cancel());
            assertFalse(handle.isDone());
            assertEquals(1, scheduler.pendingTaskCount());
            release.countDown();
            callback.get(5, TimeUnit.SECONDS);
            assertTrue(handle.isDone());
            assertEquals(0, scheduler.pendingTaskCount());
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void handlesEntityRetirementExactlyOnceWhenTheNativeSchedulerRejectsIt() {
        FakeBackend backend = new FakeBackend();
        backend.entityRejected = true;
        backend.callRetirementBeforeRejectingEntity = true;
        PaperVaelithScheduler scheduler = scheduler(backend, 10, 10);
        AtomicInteger retiredCalls = new AtomicInteger();

        TaskHandle handle = scheduler.scheduleEntity(
                proxy(Entity.class), 1, ignored -> {
                    throw new AssertionError("retired entity task must not execute");
                }, retiredCalls::incrementAndGet
        );

        assertEquals(1, retiredCalls.get());
        assertTrue(handle.isDone());
        assertFalse(handle.isCancelled());
        assertEquals(0, scheduler.pendingTaskCount());
        scheduler.close();
    }

    @Test
    void schedulingFailureReleasesCapacityAndReportsTheOriginalCause() {
        FakeBackend backend = new FakeBackend();
        backend.failNextGlobal = true;
        PaperVaelithScheduler scheduler = scheduler(backend, 1, 1);

        SchedulerException failure = assertThrows(
                SchedulerException.class, () -> scheduler.scheduleGlobal(0, () -> {
                })
        );
        assertTrue(failure.getCause() instanceof IllegalStateException);
        assertEquals(0, scheduler.pendingTaskCount());

        TaskHandle accepted = scheduler.scheduleGlobal(0, () -> {
        });
        assertFalse(accepted.isDone());
        scheduler.close();
    }

    @Test
    void rejectsInvalidDelaysAndLocationsBeforeSubmitting() {
        FakeBackend backend = new FakeBackend();
        PaperVaelithScheduler scheduler = scheduler(backend, 10, 10);

        assertThrows(IllegalArgumentException.class,
                () -> scheduler.scheduleGlobal(-1, () -> {
                }));
        assertThrows(IllegalArgumentException.class,
                () -> scheduler.scheduleAsync(Duration.ofNanos(-1), () -> {
                }));
        assertThrows(NullPointerException.class,
                () -> scheduler.scheduleRegion(new Location(null, 0, 0, 0), 0, () -> {
                }));
        assertTrue(backend.tasks.isEmpty());
        scheduler.close();
    }

    @Test
    void callbackFailureDoesNotLeakThePendingTaskSlot() {
        FakeBackend backend = new FakeBackend();
        PaperVaelithScheduler scheduler = scheduler(backend, 1, 1);
        TaskHandle failed = scheduler.scheduleGlobal(0, () -> {
            throw new IllegalStateException("callback failure");
        });

        backend.tasks.getFirst().fire();

        assertTrue(failed.isDone());
        assertEquals(0, scheduler.pendingTaskCount());
        scheduler.close();
    }

    @Test
    void terminalHandlesReleaseNativeTaskReferences() throws ReflectiveOperationException {
        FakeBackend backend = new FakeBackend();
        PaperVaelithScheduler scheduler = scheduler(backend, 10, 10);
        TaskHandle completed = scheduler.scheduleGlobal(1, () -> {
        });
        TaskHandle cancelled = scheduler.scheduleGlobal(1, () -> {
        });
        TaskHandle retired = scheduler.scheduleEntity(
                proxy(Entity.class), 1, ignored -> {
                }, () -> {
                }
        );

        assertNotNull(nativeTaskReference(completed));
        assertNotNull(nativeTaskReference(cancelled));
        assertNotNull(nativeTaskReference(retired));

        backend.tasks.get(0).fire();
        assertTrue(cancelled.cancel());
        backend.tasks.get(2).retire();

        assertNull(nativeTaskReference(completed));
        assertNull(nativeTaskReference(cancelled));
        assertNull(nativeTaskReference(retired));
        scheduler.close();
    }

    private static Object nativeTaskReference(TaskHandle handle) throws ReflectiveOperationException {
        var field = handle.getClass().getDeclaredField("nativeTask");
        field.setAccessible(true);
        return field.get(handle);
    }

    private static PaperVaelithScheduler scheduler(FakeBackend backend, int maxPending, int maxAsync) {
        return new PaperVaelithScheduler(
                backend,
                new CoreConfiguration(maxPending, maxAsync),
                new VaelithLogger(Logger.getLogger("PaperVaelithSchedulerTest"), "SchedulerTest")
        );
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            if (method.getName().equals("toString")) {
                return type.getSimpleName() + " test double";
            }
            if (method.getName().equals("hashCode")) {
                return System.identityHashCode(proxy);
            }
            if (method.getName().equals("equals")) {
                return proxy == args[0];
            }
            Class<?> returnType = method.getReturnType();
            if (!returnType.isPrimitive()) {
                return null;
            }
            if (returnType == boolean.class) {
                return false;
            }
            if (returnType == char.class) {
                return '\0';
            }
            return 0;
        });
    }

    private static final class FakeBackend implements SchedulerBackend {
        private final List<RecordedTask> tasks = Collections.synchronizedList(new ArrayList<>());
        private boolean entityRejected;
        private boolean callRetirementBeforeRejectingEntity;
        private boolean failNextGlobal;
        private RegionCoordinates lastRegion;
        private long lastAsyncDelay;
        private TimeUnit lastAsyncUnit;

        @Override
        public PlatformTask scheduleEntity(Entity entity, long delayTicks, Runnable action, Runnable retired) {
            if (entityRejected) {
                if (callRetirementBeforeRejectingEntity) {
                    retired.run();
                }
                return null;
            }
            return add("ENTITY", delayTicks, action, retired);
        }

        @Override
        public PlatformTask scheduleRegion(
                World world,
                int chunkX,
                int chunkZ,
                long delayTicks,
                Runnable action
        ) {
            lastRegion = new RegionCoordinates(world, chunkX, chunkZ);
            return add("REGION", delayTicks, action, null);
        }

        @Override
        public PlatformTask scheduleGlobal(long delayTicks, Runnable action) {
            if (failNextGlobal) {
                failNextGlobal = false;
                throw new IllegalStateException("simulated platform rejection");
            }
            return add("GLOBAL", delayTicks, action, null);
        }

        @Override
        public PlatformTask scheduleAsync(long delay, TimeUnit unit, Runnable action) {
            lastAsyncDelay = delay;
            lastAsyncUnit = unit;
            return add("ASYNC", delay, action, null);
        }

        private RecordedTask add(String context, long delay, Runnable action, Runnable retired) {
            RecordedTask task = new RecordedTask(context, delay, action, retired);
            tasks.add(task);
            return task;
        }
    }

    private static final class RecordedTask implements SchedulerBackend.PlatformTask {
        private final String context;
        private final long delay;
        private final Runnable action;
        private final Runnable retired;
        private boolean cancelled;

        private RecordedTask(String context, long delay, Runnable action, Runnable retired) {
            this.context = context;
            this.delay = delay;
            this.action = action;
            this.retired = retired;
        }

        @Override
        public void cancel() {
            cancelled = true;
        }

        private void fire() {
            action.run();
        }

        @SuppressWarnings("unused")
        private void retire() {
            if (retired != null) {
                retired.run();
            }
        }
    }

    private record RegionCoordinates(World world, int chunkX, int chunkZ) {
    }
}
