# Acceptance and testing

Each phase defines concrete acceptance tests before implementation. Unit tests for domain rules; integration tests for real storage, migrations and network protocol; real server tests for Paper/Folia/Velocity behavior; web end-to-end tests for authorization and publishing. Pin tested version matrix, include exact commands and outcomes. Never label mocks or compilation alone as platform validation.

## Phase 0 commands

- Java build: `.\gradlew.bat clean build` (Windows) or `./gradlew clean build` (POSIX). The Gradle toolchain compiles with Java 21; Gradle itself may run on Java 25.
- Workspace: `pnpm install --frozen-lockfile` (Node 22+; Phase 0 workspace has no app dependencies).
- Primary local smoke: use Leaf 1.21.11 from `development/leaf/`, Java 25, and the scripts in `development/README.md`. The provisioner leaves `eula=false`; accept it yourself before startup. Test startup, `/vaelith` by local RCON, and graceful `stop`.
- Folia smoke: repeat against Folia 1.21.11 in `development/folia/` on port 25566. The descriptor declares support for the current Phase 1 core; player-driven entity/region migration and multi-region checks remain outstanding. Re-audit before adding behavior.
- Paper upstream compatibility: `development/paper/` is reserved for future checks. Keep the Paper 1.21.11 API as the compile baseline; do not add Leaf API dependencies.
- Velocity: `development/velocity/` is reserved for a future phase.

Provisioning and runtime verification (2026-11-29): Leaf stable build 185 and Folia stable build 14 were downloaded from official services and matched their published SHA-256 checksums and sizes (full values are in `docs/PHASE_0.md` and ignored local verification records). On both servers, Vaelith initialized, `/vaelith` returned `Vaelith 0.1.0-SNAPSHOT is running.`, and RCON `stop` resulted in plugin disable, world saves, process exit, and closed listeners. Both game and RCON sockets were verified on loopback only. The log scan found no errors/exceptions; only the environmental/upstream warnings described in `docs/PHASE_0.md`. The Java 21 bytecode build passed, `folia-supported: true` was present in the built descriptor, and both runtime/config directories are ignored by Git.

Minimum recurring regressions: startup/shutdown, disabled modules, invalid config, permissions/tenant boundary, concurrent economy transfers, idempotent claims, duplicate events, backend outage and reconnect, crash/restore, stale permissions, thread ownership, malicious inputs and secret redaction. Use fixtures, disposable DBs and bounded test servers; no production secrets or data.

Phase status: planned → in progress → awaiting approval → approved. Blocked phases list evidence and alternatives. Human acceptance needed for major phases. CI runs feasible automated tests; actual Minecraft smoke tests may require manually provisioned runtime and EULA acceptance.

## Phase 1 core infrastructure

- Automated: `.\gradlew.bat clean build --warning-mode all`. JUnit tests assert configuration validation, module order/missing/circular dependencies, lifecycle rollback and shutdown failure handling, service typing/cleanup, native-adapter routing, cancellation, retirement callbacks, queue limits and concurrent submission.
- Real runtime check: start and test Leaf and Folia sequentially using `development/README.md`; run `/vaelith` and, from RCON, `vaelith scheduler-check 1`. Verify log ownership checks for global and async, cancellation diagnostic, then queue `vaelith scheduler-check 1200` and gracefully stop. Exact results and the player-only test procedure are in `docs/PHASE_1.md`.
- Player/manual: use an operator player to run `/vaelith scheduler-check 100`; repeat during region movement and disconnect to validate entity ownership, region ownership and retirement. Use two players in separate regions for concurrency. Automated backend fakes do not establish these platform behaviors.
- Invalid config: temporarily give Leaf's local `plugins/Vaelith/config.yml` a non-integer scheduler limit, start it, confirm Vaelith fails to enable with a validation error, stop the server and restore the file. Never commit runtime configs or EULA acceptance.

Verification recorded 2026-11-29: 21 JUnit tests passed. Leaf build 185 and Folia build 14 passed console-driven global/async ownership checks, cancellation and queued-task shutdown cancellation with Java 25. Player-driven entity/region execution, migration, retirement, concurrent independent regions, and Paper runtime remain unverified.
