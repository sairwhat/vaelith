# Phase 3 — Player Identity

**Status:** Implementation complete; awaiting human approval.
**Branch:** `feature/phase-3-player-identity`
**Approval:** Not granted. Phase 4 and later remain unauthorized.
**Decision record:** `docs/ADR/0005-player-identity-foundation.md` remains proposed.

## Delivered

- Immutable random Vaelith player IDs independent of usernames and provider UUIDs.
- Exact provider-plus-external-UUID resolution within configured network-global tenant/network scope. No username lookup, ownership inference, automatic linking, or cross-provider merging.
- Explicit online-mode/Mojang and offline/unverified provenance. The implementation does not accept trusted-proxy assertions and does not implement authentication or authorization.
- Additive Flyway V1 schema for profiles, identity mappings, username-change history, and bounded string preferences. All rows use scoped keys and profile foreign keys.
- Asynchronous identity service using bounded `StorageService` transactions, a bounded two-minute profile cache, a capacity-limited session registry, stale-session tokens, and immutable lifecycle events.
- Bukkit join/quit integration that captures immutable input on the player event, performs storage off tick threads, and returns through `VaelithScheduler` to revalidate and emit lifecycle events on the player's owner context.
- Additive configuration defaults for standalone tenant/network IDs and cache/session bounds. Defaults are merged in memory without rewriting existing user configuration.
- Flyway now uses Vaelith's plugin classloader and treats a missing configured migration location as an initialization error. The first Leaf smoke found that the default thread context classloader did not discover the shaded migration; both runtime checks passed after this correction.

Authentication, account linking/merging, permissions, economy, backend, web, and all Phase 4+ work remain out of scope.

## Verification

- `.\gradlew.bat clean build --warning-mode all --no-daemon --max-workers=1 "-Dorg.gradle.jvmargs=-Xmx512m -XX:MaxMetaspaceSize=256m"` — passed; 44 tests, zero failures/errors. Coverage includes SQLite and PostgreSQL migrations/restart, provider/provenance boundaries, offline lookup, username changes/history, preferences and stale writes, tenant/network isolation, concurrent profile creation, duplicate sessions, reconnect/stale callbacks, storage failure, shutdown, and configuration defaults.
- Leaf 1.21.11 build 185, Temurin 25.0.5+8 — identity module initialized, SQLite 3.54 loaded, Flyway validated/applied V1 on the storage worker, `/vaelith` RCON check passed, and graceful shutdown passed.
- Folia 1.21.11 build 14, Temurin 25.0.5+8 — same startup/migration/RCON/shutdown checks passed.
- Both existing local SQLite files were retained and additively migrated; neither was deleted or replaced. Their content hashes changed as expected because Flyway metadata and V1 tables were added. The local Leaf/Folia processes are stopped after testing.
- The existing Testcontainers suite exercised PostgreSQL 18.7 with the identity migration and behavior tests; no development Compose database volume or production database was altered.
- The Leaf/Folia smoke used the existing localhost-only development servers, `-Xms512m -Xmx1G`, and the already accepted local EULAs. Both servers returned to a stopped state.

## Limitations and remaining checks

- No authenticated Minecraft client was available. Real player join/quit/reconnect and the identity lifecycle event/entity-owner handoff were **not** manually exercised on Leaf or Folia. The automated tests do not prove Paper/Folia event behavior; see `docs/COMPATIBILITY.md`.
- Paper runtime compatibility remains untested.
- Phase 1's Folia two-player independent-region concurrency and real-server in-flight shutdown checks remain deferred.
- A shared PostgreSQL profile cache is process-local and may be stale for up to two minutes when another server updates the same profile. Multi-server timestamp ordering depends on host clocks.
- Complete transitive dependency-license inventory remains required before public distribution.
- No manual session-event, Paper, multi-player, or licensing checks are claimed as passed.

## Decisions and next dependencies

- ADR-0005 is proposed, not approved. The network-global identity namespace, provenance policy, local cache staleness, and session lifecycle contract remain subject to human Phase 3 approval.
- Phase 3 must not be treated as approved by this implementation record. Obtain human review, including a player-driven Leaf/Folia lifecycle check, before approving the phase.
- Do not begin authentication, linking/merging, permissions, or any Phase 4 work without separate approval.
