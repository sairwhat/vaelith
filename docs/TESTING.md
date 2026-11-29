# Acceptance and testing

Each phase defines concrete acceptance tests before implementation. Unit tests for domain rules; integration tests for real storage, migrations and network protocol; real server tests for Paper/Folia/Velocity behavior; web end-to-end tests for authorization and publishing. Pin tested version matrix, include exact commands and outcomes. Never label mocks or compilation alone as platform validation.

## Phase 0 commands

- Java build: `.\gradlew.bat clean build` (Windows) or `./gradlew clean build` (POSIX). The Gradle toolchain compiles with Java 21; Gradle itself may run on Java 25.
- Workspace: `pnpm install --frozen-lockfile` (Node 22+; Phase 0 workspace has no app dependencies).
- Paper smoke (manual, not yet run): provision Paper 1.21.11 separately using a lawful source, use Java 25 per current Paper runtime docs, accept the server EULA yourself, place `build/libs/vaelith-0.1.0-SNAPSHOT.jar` in `plugins/`, start the server, confirm Vaelith enables, run `/vaelith`, then issue `stop` and confirm clean disable.
- Folia smoke (manual, not yet run): repeat against a separately provisioned Folia 1.21.11 build. Do not enable `folia-supported` or claim support based on startup alone; later scheduler ownership tests are required.

Minimum recurring regressions: startup/shutdown, disabled modules, invalid config, permissions/tenant boundary, concurrent economy transfers, idempotent claims, duplicate events, backend outage and reconnect, crash/restore, stale permissions, thread ownership, malicious inputs and secret redaction. Use fixtures, disposable DBs and bounded test servers; no production secrets or data.

Phase status: planned → in progress → awaiting approval → approved. Blocked phases list evidence and alternatives. Human acceptance needed for major phases. CI runs feasible automated tests; actual Minecraft smoke tests may require manually provisioned runtime and EULA acceptance.
