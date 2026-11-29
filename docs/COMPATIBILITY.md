# Runtime compatibility and verification matrix

Updated: 2026-11-30. “Deferred” and “not run” are outstanding tests, not completed compatibility claims.

## Phase 1 core infrastructure

| Area | Runtime/version | Status | Evidence / required follow-up |
|---|---|---|---|
| Startup, command, entity/region/global/async scheduler ownership, retirement, queued-work cancellation | Leaf 1.21.11 stable build 185; Temurin 25.0.5+8 | Passed | Final Phase 1 artifact; localhost-only, online-mode and secure profiles enabled. |
| Startup, command, entity/region/global/async scheduler ownership, migration, retirement, queued-work cancellation | Folia 1.21.11 stable build 14; Temurin 25.0.5+8 | Passed, with concurrency gap | Final artifact passed ownership, retirement, and shutdown checks. Migration passed on the initial Phase 1 artifact: player teleported before the delayed entity callback, which verified entity ownership afterward. |
| Independent-region concurrency with two authenticated players | Folia 1.21.11 stable build 14 | **Deferred — not run** | A second authenticated player/account was unavailable. Do not approve gameplay features that rely on independent-region concurrency until this test passes. |
| Real-server shutdown while a callback is already in flight | Leaf 1.21.11 stable build 185 and Folia 1.21.11 stable build 14 | **Deferred — not run** | Automated tests cover non-blocking shutdown while a callback is in flight, but that does not establish real-server behavior. Complete before production release. |
| Upstream Paper runtime compatibility | Paper 1.21.11; compile API `1.21.11-R0.1-SNAPSHOT` | **Not run** | No Paper server was provisioned. Complete a real startup, scheduler, and shutdown smoke before production release. |

## Phase 2 storage

| Area | Runtime/version | Status | Evidence / required follow-up |
|---|---|---|---|
| SQLite migrations, restart persistence, transaction rollback, concurrent writes, scope isolation, queue/shutdown, isolated native driver loading | Xerial SQLite JDBC 3.54.1.0 (SQLite 3.54.1); Temurin 25.0.5+8; Gradle 9.9.3 | Passed in JUnit integration tests | File-backed temporary SQLite database; WAL/foreign-key/busy-timeout connection config; test-only Flyway migrations; no production domain tables. A dedicated test also opens the pinned driver through a child-first loader and verifies the native SQLite 3.54.1 engine. |
| PostgreSQL migrations, restart persistence, transaction rollback, concurrent writes, scope isolation | PostgreSQL 18.7 official `postgres:18.7-alpine3.23`; pgJDBC 42.7.15; Testcontainers 2.0.5; Temurin 25.0.5+8 | Passed in Testcontainers integration test | Disposable local Docker container, no mocks. Development Compose is separately pinned to the same image. |
| Leaf plugin runtime with bundled storage dependencies and SQLite startup/shutdown | Leaf 1.21.11 stable build 185; Temurin 25.0.5+8; SQLite 3.54 | Passed | Deployed final shaded JAR; asynchronous SQLite readiness and Flyway provider version confirmed; database created at `development/leaf/plugins/Vaelith/vaelith.db`; RCON `/vaelith` passed; graceful server stop closed Hikari. Leaf also bundles SQLite JDBC 3.49.1.0; the plugin's child-first SQLite loader correctly used its pinned 3.54.1.0 driver/native library. |
| Folia plugin runtime with bundled storage dependencies and SQLite startup/shutdown | Folia 1.21.11 stable build 14; Temurin 25.0.5+8; SQLite 3.54 | Passed | Deployed final shaded JAR; asynchronous SQLite readiness and Flyway provider version confirmed; database created at `development/folia/plugins/Vaelith/vaelith.db`; RCON `/vaelith` passed; graceful server stop closed Hikari. Folia also bundles SQLite JDBC 3.49.1.0; the plugin's child-first SQLite loader correctly used its pinned 3.54.1.0 driver/native library. |

PostgreSQL tests require Docker and use the official image; the exact runtime is reported by Testcontainers. Leaf/Folia launch was run with `-Xms512m -Xmx1G` because the development machine hit a native-memory allocation failure with the helper's default `-Xms1G -Xmx2G`; both bounded-heap runs completed storage readiness and graceful shutdown. Mocked storage or a successful compile does not count as provider compatibility. Phase 1's independent-region concurrency, real-server in-flight shutdown, and Paper runtime checks remain deferred above.
