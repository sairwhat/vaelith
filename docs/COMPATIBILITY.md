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

Record the exact SQLite/JDBC, PostgreSQL container, driver, and JVM versions exercised here after implementation. Tests against mocks or a successful compile do not count as provider compatibility results.
