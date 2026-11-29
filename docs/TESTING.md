# Acceptance and testing

Each phase defines concrete acceptance tests before implementation. Unit tests for domain rules; integration tests for real storage, migrations and network protocol; real server tests for Paper/Folia/Velocity behavior; web end-to-end tests for authorization and publishing. Pin tested version matrix, include exact commands and outcomes. Never label mocks or compilation alone as platform validation.

## Phase 0 commands

- Java build: `.\gradlew.bat clean build` (Windows) or `./gradlew clean build` (POSIX). The Gradle toolchain compiles with Java 21; Gradle itself may run on Java 25.
- Workspace: `pnpm install --frozen-lockfile` (Node 22+; Phase 0 workspace has no app dependencies).
- Primary local smoke: use Leaf 1.21.11 from `development/leaf/`, Java 25, and the scripts in `development/README.md`. The provisioner leaves `eula=false`; accept it yourself before startup. Test startup, `/vaelith` by local RCON, and graceful `stop`.
- Folia smoke: repeat against the separately provisioned Folia 1.21.11 build in `development/folia/` and port 25566. Do not enable `folia-supported` or claim support based on startup alone; later scheduler ownership tests are required.
- Paper upstream compatibility: `development/paper/` is reserved for future checks. Keep the Paper 1.21.11 API as the compile baseline; do not add Leaf API dependencies.
- Velocity: `development/velocity/` is reserved for a future phase.

Provisioning verification (2026-11-29): Leaf 1.21.11 stable build 185 (`leaf-1.21.11-185.jar`, 83,957,864 bytes, SHA-256 `770de08e38a207e814be0154fd0bea6606b301581338a113bcfc989765977432`) and Folia 1.21.11 stable build 14 (`folia-1.21.11-14.jar`, 55,082,693 bytes, SHA-256 `f52c408490a0225611e67907a3ca19f7e6da2c6bc899e715d5f46844e7103c39`) were downloaded from official services and matched their published checksums and sizes. Leaf deployment completed. Both EULA files remain `eula=false`; the start-script refusal guard passed. No server startup, command, or shutdown smoke has been performed.

Minimum recurring regressions: startup/shutdown, disabled modules, invalid config, permissions/tenant boundary, concurrent economy transfers, idempotent claims, duplicate events, backend outage and reconnect, crash/restore, stale permissions, thread ownership, malicious inputs and secret redaction. Use fixtures, disposable DBs and bounded test servers; no production secrets or data.

Phase status: planned → in progress → awaiting approval → approved. Blocked phases list evidence and alternatives. Human acceptance needed for major phases. CI runs feasible automated tests; actual Minecraft smoke tests may require manually provisioned runtime and EULA acceptance.
