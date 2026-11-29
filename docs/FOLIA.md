# Folia and thread ownership

- Entity scheduler for player/entity operations, following entity migration; handle retirement/disconnect callbacks. Region scheduler for location-owned block/chunk operations. Global scheduler only for operations explicitly safe there. Async executor for storage/network/hashing; never use it for unsafe Bukkit access.
- VaelithScheduler is the only scheduler entry point for domain code. Platform adapters expose cancellation, lifecycle ownership, safe handoff and error reporting; do not treat scheduler context as a universal lock.
- Capture immutable identifiers/data on the owning thread, execute blocking work off tick threads, return to the correct owner and revalidate player/session/permissions before side effects.
- Use async teleport APIs where supported; do not block on futures. Cross-region operations are coordinated steps, not one global task. Handle timeouts, disconnects and world unload.
- Immutable permission/config snapshots; concurrent collections alone are not sufficient for compound invariants. Use atomic transactions or explicit synchronization without holding locks across callbacks.
- Cancel tasks, reject new work and bound draining during disable. No thread leaks or unsafe plugin-wide reload.
- Inventory events: identify custom holders, block prohibited click/drag paths, defer open/close where required, revalidate menu session and permissions. Test shifts, hotbar swaps, double clicks, cursor items and disconnects.

Acceptance: real Paper and Folia startup/shutdown, simultaneous players in independent regions, cross-region teleport and inventory operations, asynchronous storage failures and no reported thread violations. Record exact builds and logs; a `folia-supported` flag is not evidence.

Phase 0 verification: the command-only Vaelith plugin passed startup, RCON command, and shutdown on Folia 1.21.11 build 14 (Java 25). This does not satisfy the broader acceptance above or validate scheduler ownership for features that access entities, regions, world state, or asynchronous work.

Phase 1 adds `VaelithScheduler` backed by the native Paper entity/region/global/async schedulers. Automated tests use a fake backend; actual Folia build 14 startup, global ownership assertion, async non-global assertion, queued-task cancellation, and shutdown passed on 2026-11-29. The player diagnostic asserts entity/region ownership inside callbacks, but it has not yet been run by a player. Migration, retirement, multiple independent players/regions, and in-flight shutdown behavior remain manual gaps in `docs/PHASE_1.md`.
