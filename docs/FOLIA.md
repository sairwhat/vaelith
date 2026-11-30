# Folia and thread ownership

- Entity scheduler for player/entity operations, following entity migration; handle retirement/disconnect callbacks. Region scheduler for location-owned block/chunk operations. Global scheduler only for operations explicitly safe there. Async executor for storage/network/hashing; never use it for unsafe Bukkit access.
- VaelithScheduler is the only scheduler entry point for domain code. Platform adapters expose cancellation, lifecycle ownership, safe handoff and error reporting; do not treat scheduler context as a universal lock.
- Capture immutable identifiers/data on the owning thread, execute blocking work off tick threads, return to the correct owner and revalidate player/session/permissions before side effects.
- Use async teleport APIs where supported; do not block on futures. Cross-region operations are coordinated steps, not one global task. Handle timeouts, disconnects and world unload.
- Immutable permission/config snapshots; concurrent collections alone are not sufficient for compound invariants. Use atomic transactions or explicit synchronization without holding locks across callbacks.
- Cancel tasks, reject new work and bound draining during disable. No thread leaks or unsafe plugin-wide reload.
- Storage opens providers and applies migrations asynchronously. Transactions run on a bounded storage-owned executor and never access Bukkit. Shutdown rejects/cancels pending work and closes the pool off the server thread; storage work must not depend on Folia scheduler ownership.
- Player identity captures the platform UUID, username, and configured online-mode evidence on join; profile persistence runs only through `StorageService`. Session activation is token-checked after asynchronous completion, then lifecycle events are returned through the entity scheduler and revalidated on that entity's owner. Quit, entity retirement, reconnect, queue saturation and module shutdown release bounded pending-join capacity and invalidate stale sessions without blocking a tick thread.
- Inventory events: identify custom holders, block prohibited click/drag paths, defer open/close where required, revalidate menu session and permissions. Test shifts, hotbar swaps, double clicks, cursor items and disconnects.

Acceptance: real Paper and Folia startup/shutdown, simultaneous players in independent regions, cross-region teleport and inventory operations, asynchronous storage failures and no reported thread violations. Record exact builds and logs; a `folia-supported` flag is not evidence.

Phase 0 verification: the command-only Vaelith plugin passed startup, RCON command, and shutdown on Folia 1.21.11 build 14 (Java 25). This does not satisfy the broader acceptance above or validate scheduler ownership for features that access entities, regions, world state, or asynchronous work.

Phase 1 adds `VaelithScheduler` backed by the native Paper entity/region/global/async schedulers. On Folia 1.21.11 build 14, player diagnostics verified entity/region/global/async ownership; a cross-region teleport completed before the delayed entity callback, and disconnect exercised entity retirement. Updated-artifact shutdown cancelled queued work. Two-player independent-region concurrency, Paper runtime coverage, and a real-server callback already in flight during shutdown remain gaps; see `docs/PHASE_1.md`.
