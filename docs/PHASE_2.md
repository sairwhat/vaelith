# Phase 2 — Storage & Scope Management

Status: approved by the human on 2026-11-30.
Verified: 2026-11-30.

## Approval record

The human explicitly approved Phase 2 on 2026-11-30 after the Compose-backed PostgreSQL runtime verification on Leaf and Folia. This approval covers Phase 2 only. It does not close any compatibility checks deferred from Phase 1, certify untested runtimes, or waive distribution-related licensing work.

## Delivered

- SQLite remains the standalone default; PostgreSQL is an explicitly configured alternative. HikariCP and Flyway initialization and transactions run on bounded storage workers and expose asynchronous readiness/results.
- Provider startup fails closed. Transactions commit on success and roll back on failure; migrations are versioned, checksummed, validated, and cannot be destructively cleaned or automatically baselined.
- Exact Global/Group/Local scope keys include tenant and network IDs. No production domain tables were introduced.
- Runtime dependencies are pinned and bundled with the plugin. `docs/THIRD_PARTY_NOTICES.md` lists direct dependencies but explicitly requires a full transitive-license inventory before public distribution.

## Verification

- The 2026-11-30 final Gradle build passed all 37 JUnit tests, including real SQLite/PostgreSQL integration, migration-failure rollback and resource cleanup, queue/shutdown behavior, and scope isolation.
- The committed Compose service using PostgreSQL 18.7 was started and health-checked. Its separate non-superuser application role authenticated over TCP.
- Leaf 1.21.11 build 185 and Folia build 14 were each tested sequentially against PostgreSQL and SQLite. PostgreSQL readiness, Flyway validation/repeatability, restart persistence, RCON, graceful pool closure, and fail-closed behavior during database unavailability were checked. Database work appeared on storage workers; unavailable PostgreSQL did not trigger SQLite fallback.
- Existing local SQLite databases were preserved. The server configs were restored to SQLite, generated credentials and the disposable persistence probe were removed, and the PostgreSQL data volume was preserved. Detailed results and versions are in `docs/COMPATIBILITY.md` and `docs/TESTING.md`.

## Deferred checks and follow-up

- Paper runtime compatibility remains not run.
- Folia independent-region concurrency with two authenticated players and real-server shutdown with a callback already in flight remain deferred.
- The above checks remain release gates; Phase 2 approval does not waive them. Complete the full transitive dependency-license inventory before public distribution.
- Phase 3 Player Identity is a separate authorized phase. Authentication, account linking/merging, permissions, and all later phases are outside this approval.
