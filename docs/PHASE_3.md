# Phase 3 — Player Identity

**Status:** Approved by the human on 2026-11-30.
**Branch:** `feature/phase-3-player-identity`
**Approval:** Phase 3 implementation and verification approved. At that time, ADR-0005's architecture was not accepted; it was subsequently accepted with amendment during Phase 4A approval on 2026-11-30.
**Decision record:** `docs/ADR/0005-player-identity-foundation.md`.

## Approval record

The human explicitly approved the Phase 3 implementation and verification results on 2026-11-30. The Phase 3 approval did not accept ADR-0005 or waive the compatibility and licensing requirements below. ADR-0005 was later accepted with amendment in Phase 4A. Phase 4B.1 was approved after review, and Phase 4B.2 was separately authorized for an isolated feasibility prototype; later subphases remain unauthorized.

## Delivered

- Immutable random Vaelith player IDs independent of usernames and provider UUIDs.
- Exact provider-plus-external-UUID resolution within configured network-global tenant/network scope. No username lookup, ownership inference, automatic linking, or cross-provider merging.
- Explicit online-mode/Mojang and offline/unverified provenance. The implementation does not accept trusted-proxy assertions and does not implement authentication or authorization.
- Additive Flyway V1 schema for profiles, identity mappings, username-change history, and bounded string preferences. All rows use scoped keys and profile foreign keys.
- Asynchronous identity service using bounded `StorageService` transactions, a bounded two-minute profile cache, a capacity-limited session registry, stale-session tokens, and immutable lifecycle events.
- Bukkit join/quit integration that captures immutable input on the player event, performs storage off tick threads, and returns through `VaelithScheduler` to revalidate and emit lifecycle events on the player's owner context.
- Generation-fenced cache invalidation after every successful profile resolution, including a stale/superseded callback, so delayed pre-update reads cannot repopulate stale local cache entries.
- Additive configuration defaults for standalone tenant/network IDs and cache/session bounds. Defaults are merged in memory without rewriting existing user configuration.
- Flyway now uses Vaelith's plugin classloader and treats a missing configured migration location as an initialization error. The first Leaf smoke found that the default thread context classloader did not discover the shaded migration; both runtime checks passed after this correction.

Authentication implementation, account linking/merging, permissions, economy, backend, web, and Phase 4B work were outside Phase 3. Phase 4A and 4B.1 were later approved; Phase 4B.2 was separately authorized as a prototype only. Later work remains unauthorized; see `docs/ROADMAP.md`.

## Verification

- `.\gradlew.bat clean build --warning-mode all --no-daemon --max-workers=1 "-Dorg.gradle.jvmargs=-Xmx512m -XX:MaxMetaspaceSize=256m"` — passed; 46 tests, zero failures/errors. Coverage includes SQLite and PostgreSQL migrations/restart, provider/provenance boundaries, offline lookup, username changes/history, preferences and stale writes, tenant/network isolation, concurrent profile creation, duplicate sessions, reconnect/stale callbacks, cache invalidation fencing, storage failure, shutdown, and configuration defaults.
- Leaf 1.21.11 build 185, Temurin 25.0.5+8 — online-mode join created one SQLite profile and emitted `PROFILE_CREATED` then `SESSION_STARTED`; normal reconnect, rapid reconnect, restart reuse, and normal-quit `SESSION_ENDED` were observed. UUID/provenance and record counts matched read-only database inspection. Graceful shutdown cleared the session registry and closed storage.
- Folia 1.21.11 build 14, Temurin 25.0.5+8 — the same join/reconnect/restart checks passed; lifecycle events ran on the owning region scheduler thread. Normal quit emitted `SESSION_ENDED`. Shutdown cleared sessions and closed storage without a per-player end event.
- Leaf 1.21.11 build 185 with PostgreSQL 18.7 from the existing Compose container — V1 was applied to an empty application schema; an authenticated join created one record, and reconnects after an abrupt host-memory crash and after graceful shutdown/restart reused the same internal ID while advancing last-seen. Flyway validated V1 on each restart, and graceful shutdown left zero application TCP connections. One test profile remains in the existing named volume; no rows or volume were deleted.
- Both existing SQLite files were retained. The Leaf SQLite file contains its one manually tested profile; its SHA-256 remained unchanged throughout the PostgreSQL run. The temporary PostgreSQL config change was restored byte-for-byte, both server configs are back on SQLite, and the Compose container is stopped with its original named volume attached.
- The Compose PostgreSQL test used the password from the existing container environment (not YAML or a JDBC URL) and temporary `ssl-mode: disable` for the localhost-only service, which has no TLS. Secrets were not printed. A temporary event observer was used for real-player event evidence and removed afterward.
- The full Testcontainers suite exercised PostgreSQL 18.7 migrations and behavior. Paper runtime, two-player independent-region Folia concurrency, real-server in-flight callback shutdown, and full transitive-license inventory remain outstanding. ADR-0005 was accepted with amendment after the Phase 3 approval. Current authentication phase status is tracked in `docs/ROADMAP.md`.

## Limitations and remaining checks

- Manual real-player identity lifecycle and event-owner handoff checks passed on Leaf and Folia, as well as PostgreSQL-backed Leaf persistence. These checks do not establish Paper compatibility or two-player independent-region Folia concurrency; see `docs/COMPATIBILITY.md`.
- Paper runtime compatibility remains untested.
- Phase 1's Folia two-player independent-region concurrency and real-server in-flight shutdown checks remain deferred.
- A shared PostgreSQL profile cache is process-local and may be stale for up to two minutes when another server updates the same profile. Multi-server timestamp ordering depends on host clocks.
- Complete transitive dependency-license inventory remains required before public distribution.
- No manual username-change event was claimed; the test account's username did not change during this run.

## Decisions and next dependencies

- ADR-0005 is accepted with amendment; see its Phase 4A approval record. V2 in Phase 4B.1 separates canonical provider, authentication method, and assurance source while preserving existing records.
- Phase 4A and Phase 4B.1 are approved. The Phase 4B.1 authentication contracts remain unwired. Phase 4B.2 is separately authorized for isolated feasibility work only; production authentication integration, identity linking/merging, permissions, and later work remain gated.
