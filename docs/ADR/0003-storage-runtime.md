# ADR-0003: JDBC storage runtime and migrations

- Status: Proposed; implemented provisionally in the Phase 2 branch, pending human phase approval
- Date: 2026-11-30

## Context

Phase 2 requires standalone SQLite, PostgreSQL as an alternative, versioned schema changes, transactions, bounded off-thread database work, and a plugin artifact that works on Paper-derived runtimes. Module lifecycle callbacks are synchronous and must not block server threads.

## Decision

- Use HikariCP 7.1.0 with Xerial SQLite JDBC 3.54.1.0 and pgJDBC 42.7.15. Package runtime libraries in the plugin JAR with Shadow 9.6.1 and merge `ServiceLoader` descriptors; do not rely on a server downloading third-party libraries. The SQLite JDBC package is loaded through a plugin-owned child-first loader from the packaged JAR because Leaf/Folia expose an older server-level Xerial driver; keep its native `org.sqlite` package unrelocated because the native library binds JNI symbols to those class names. The loader lives for the storage pool lifetime and closes during asynchronous shutdown.
- Use Flyway Open Source 13.13.0 (`org.flywaydb` coordinates) for ordered/checksummed migrations. Include its PostgreSQL database adapter and exclude the transitive CockroachDB adapter; SQLite support is provided by Flyway Core. Disable destructive `clean` and automatic baselining. No domain tables are introduced in this phase.
- Initialize the selected pool and apply migrations on the storage worker, not during plugin/module callbacks. Expose readiness asynchronously. A required provider failure schedules a fail-closed plugin disable through `VaelithScheduler`.
- Run SQLite with one transaction worker and one pooled connection per plugin instance, WAL, foreign keys, a configured busy timeout, and a bounded queue. PostgreSQL pool size equals the configured bounded worker count. Normal callback completion commits; callback/commit failure rolls back. Saturated queues reject explicitly.
- Shutdown rejects new work, interrupts workers, fails queued work, and closes the pool on a daemon cleanup thread with a bounded termination wait. Plugin shutdown never waits for database I/O on a server thread.
- Keep configuration secrets out of JDBC URLs. Resolve the PostgreSQL password from a named environment variable. Require `verify-full` by default; `verify-ca` is available for deployments with an explicit trust boundary. Disable TLS only for a loopback database used locally.

## Alternatives considered

- A bespoke migration runner was rejected: it would duplicate migration ordering, checksum, provider locking, and validation behavior already supplied by Flyway.
- An unpooled connection-per-transaction design was rejected: it would add connection setup cost and duplicate lifecycle handling. Hikari pool size is bounded by worker count.
- Paper's external-library download mechanism was rejected as the distribution strategy because the supported server matrix should not depend on runtime library resolution.
- A PostgreSQL 19 test image was not selected: 18.7 is a current patched stable release with an official image, while 19.0 was newly released during this phase.

## Consequences and limits

- Storage APIs return `CompletionStage`; callers must not block tick threads or call Bukkit from storage callbacks.
- SQLite serializes transactions within one Vaelith process. This does not coordinate multiple plugin processes that open the same SQLite file; SQLite concurrent-migration behavior is not claimed.
- Flyway's production location is `classpath:db/migration`. The migration history table is the only production schema created until a later approved phase has a concrete schema consumer. Test-only migrations exercise the actual migration engine and are not packaged.
- Real PostgreSQL compatibility requires Docker for the Testcontainers integration test. Leaf/Folia smoke results are recorded separately and do not establish upstream Paper compatibility. The isolated SQLite loader is tested in JUnit against the packaged driver source and by real Leaf/Folia startup, which must report SQLite 3.54.

## Dependency/license evidence

The selected artifact metadata and upstream sources were checked on 2026-11-30: Xerial SQLite JDBC and HikariCP are Apache-2.0; the Flyway Open Source artifacts are Apache-2.0; pgJDBC is BSD-2-Clause; Testcontainers is MIT (test scope); Shadow is Apache-2.0 (build scope). Exact versions and links are recorded in `docs/THIRD_PARTY_NOTICES.md`.
