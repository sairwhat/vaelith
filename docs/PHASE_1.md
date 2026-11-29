# Phase 1 — core infrastructure

Status: approved by the human on 2026-11-30, with compatibility gaps explicitly deferred.
Verified: 2026-11-30.

## Approval record

The human explicitly approved Phase 1 on 2026-11-30 while acknowledging and deferring the outstanding tests listed in `docs/COMPATIBILITY.md`. Independent-region concurrency must be verified before approving gameplay features that rely on those guarantees. All three deferred compatibility checks must be completed before production release. This approval covers Phase 1 only.

## Delivered

- `ModuleManager` accepts modules before startup, snapshots validated IDs/dependencies, and resolves a deterministic dependency-first order. Missing dependencies and cycles fail before any module starts. If enable fails, the failing module and prior modules are disabled in reverse attempted order; services are released even when disable callbacks fail. Normal shutdown is reverse-order and continues after individual disable failures.
- `ServiceRegistry` keys service instances by declared Java type, rejects duplicates and invalid raw registrations, and offers typed optional/required lookup. `ModuleContext` owns registrations made during enable and unregisters them on rollback or disable.
- The real `core` module registers the validated `CoreConfiguration` and `VaelithScheduler` services. No domain/gameplay modules are included.
- `PaperVaelithScheduler` uses Paper's native entity, region, global-region, and async scheduler APIs on both Paper-derived targets. It supports bounded one-shot scheduling, tick delays for entity/region/global work, `Duration` delays for async work, explicit handles/cancellation, entity-retirement callbacks, rejected-work errors, callback error logging, and non-blocking shutdown cancellation. Terminal task handles release their native scheduler-task reference, avoiding needless retention of completed callbacks and captured entities.
- Scheduling bounds are validated from `config.yml`: 1–100,000 total queued/running tasks, with 1–total async tasks. Defaults are 4,096 total and 1,024 async. Invalid values fail plugin startup; there is no runtime reload path.
- `VaelithLogger` scopes consistent messages by core/module/scheduler component. Startup logs failures and rolls back core resources before rethrowing to the plugin manager.
- `/vaelith scheduler-check [delay-ticks]` is an operator-only runtime diagnostic. It asserts global tick-thread ownership, confirms async execution is off the global tick thread, and—when invoked by a player—asserts entity and region ownership inside their respective callbacks. Its cancellation check is automatic.

### Scheduling/lifecycle contract

- The entity task receives the entity only on its owner thread. If the entity retires before execution, the supplied retirement callback is invoked instead. Paper documents that this callback runs in critical scheduler code: it must be short/non-blocking and must not access Bukkit or the retired entity.
- Region tasks are located by world and chunk coordinates; they are not a substitute for entity scheduling. Global tasks are for global-safe work only. Async callbacks must not access Bukkit state.
- `TaskHandle.cancel()` succeeds only before a callback starts. Scheduler close rejects new work, cancels queued tasks and never blocks waiting for a tick thread. A callback already running cannot be forcibly interrupted; it must be short and safe if shutdown starts concurrently. No repeating-task API is exposed in this phase.
- Queue saturation and shutdown use `RejectedExecutionException`; native scheduling failures are reported as `SchedulerException`. Entity retirement is a distinct completion path rather than an implicit fallback.
- Module lifecycle callbacks execute synchronously and must not block on I/O or scheduler futures. No storage, authentication, permissions, economy, or backend behavior was added.

## Verification

### Automated

Command:

```powershell
.\gradlew.bat clean build --warning-mode all
```

Result on 2026-11-30: `BUILD SUCCESSFUL`; 22 JUnit tests passed, 0 failed. Tests cover configuration type/range validation, deterministic module order, dependency service availability, missing/circular dependencies, startup rollback and disable failures, typed service registration/cleanup, scheduler context dispatch, chunk selection, entity retirement, callback errors, cancellation, bounded queues, concurrent submissions, non-blocking shutdown behavior for an in-flight callback, and release of native task references on terminal handles. Scheduler tests use a deterministic backend fake; they are not presented as real server validation. `javap` confirmed Java 21 bytecode (class major version 65).

### Real local runtimes

Targets were run one at a time with Temurin 25.0.5+8:

| Runtime | Build | Result |
|---|---:|---|
| Leaf 1.21.11 | stable build 185 | Final artifact enabled; `/vaelith` passed. Player diagnostic verified entity, region, global, and async ownership. Disconnect invoked entity retirement with no entity/region execution. A 1,200-tick RCON diagnostic was cancelled during graceful shutdown; the core module disabled and both listeners closed. |
| Folia 1.21.11 | stable build 14 | Final artifact enabled; `/vaelith` passed. Player diagnostic verified entity, region, global, and async ownership; disconnect invoked entity retirement. A 1,200-tick RCON diagnostic was cancelled during graceful shutdown; the core module disabled and both listeners closed. On the initial artifact, migration was verified by teleporting at 02:10:03 after scheduling at 02:10:02; the entity callback verified ownership at 02:10:08, followed by region ownership. |

On both, game and RCON listeners were loopback-only (`127.0.0.1:25565/25575` Leaf; `127.0.0.1:25566/25576` Folia), and no listener remained after shutdown. Successful-run scans showed no scheduler exception or Vaelith error. Generated runtime configuration remains ignored and matches packaged defaults.

Fail-closed startup was also exercised on Leaf: a temporarily invalid integer in the local scheduler configuration produced a clear startup error and Vaelith did not enable. The server was stopped gracefully and its local config was restored to the packaged default bytes.

### Remaining verification

Independent-region concurrency with two players remains unverified. Mineflayer's upstream documentation lists Minecraft 1.21.11 support and Microsoft authentication ([Mineflayer](https://github.com/PrismarineJS/mineflayer)), but a second licensed account was not available for this run. No automated client was authenticated or configured, no credentials or session tokens were reused, and both local servers remained `online-mode=true` with secure profiles enabled. A second authenticated player/account is required to complete this concurrency check.

No Paper server was provisioned. A real server callback already in flight when shutdown starts was not exercised; automated tests verify that shutdown does not block on or pretend to cancel such a callback. The scheduler does not interrupt an already-running callback. No Phase 2 functionality has started.

## Platform API references

The implementation was compiled against the locked Paper API `1.21.11-R0.1-SNAPSHOT`. Scheduler signatures and ownership contracts were checked against the matching API documentation:

- [Paper/Folia support guide](https://docs.papermc.io/paper/dev/folia-support/)
- [EntityScheduler](https://jd.papermc.io/paper/1.21.11/io/papermc/paper/threadedregions/scheduler/EntityScheduler.html)
- [RegionScheduler](https://jd.papermc.io/paper/1.21.11/io/papermc/paper/threadedregions/scheduler/RegionScheduler.html)
- [GlobalRegionScheduler](https://jd.papermc.io/paper/1.21.11/io/papermc/paper/threadedregions/scheduler/GlobalRegionScheduler.html)
- [AsyncScheduler](https://jd.papermc.io/paper/1.21.11/io/papermc/paper/threadedregions/scheduler/AsyncScheduler.html)
