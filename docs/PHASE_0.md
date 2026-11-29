# Phase 0 — foundation and compatibility record

Status: approved by the human on 2026-11-29.
Verified: 2026-11-29.

Approval record: The human explicitly approved Phase 0 on 2026-11-29. This approves Phase 0 only and does not constitute approval for Phase 1 or later phases.

## Implemented baseline

- Paper API baseline: `1.21.11-R0.1-SNAPSHOT`, compile-only. Paper's current project setup documentation still describes the pre-26.1 API coordinate as a snapshot; it does not support pinning an individual API build using that coordinate. Re-evaluate the baseline and dependency when upgrading. No Leaf-specific API dependency is used.
- Bytecode/toolchain: Java 21 (`options.release = 21`). IntelliJ-managed Temurin `21.0.13.1` is installed at `C:\Users\Admin\.jdks\temurin-21.0.13.1`; Temurin `25.0.5+8-LTS` is the system `JAVA_HOME`.
- Build: Gradle Wrapper `9.9.3` (pinned). Official Gradle compatibility documentation states Gradle 9.1+ runs on Java 25, and Gradle 8.4+ supports Java 21 toolchains.
- Gradle dependency versions are locked in `gradle.lockfile`; the Paper API snapshot artifact itself remains mutable upstream and cannot be pinned to a specific 1.21.11 build using Paper's documented coordinate.
- pnpm workspace: pnpm `12.23.0` pinned in root `package.json`; Node `26.13.1` satisfies current pnpm support. Shared schemas, when introduced, belong in `packages/protocol/`. No JS application or schema package is created in Phase 0.
- Paper API dependency is compile-only and no runtime libraries are bundled. No project license has been selected; do not redistribute until licensing is decided. Leaf is the primary local runtime; Folia is an explicit platform target and received a limited-scope smoke test. Paper is reserved for upstream compatibility tests. Leaf/Folia server binaries are local downloads and are not tracked in Git.

## Platform findings

- Paper's current getting-started guide states Paper requires Java 25 to run and lists Java 21 as recommended for Minecraft 1.20 through 1.21.11. The PaperMC downloads API returned Paper 1.21.11 stable build 132 (2026-05-11) and Folia 1.21.11 stable build 14 (2026-02-22) when checked. This repository targets Java 21 bytecode; use Java 25 for a Paper smoke server per the current runtime requirement.
- Folia support is declared for the current minimal plugin only. Its lifecycle and simple command do not access world, region, or entity state. The plugin passed a Leaf and Folia startup/command/shutdown smoke test; this is not evidence for future features or scheduler ownership beyond this limited scope.
- Current Velocity documentation requires Java 25. Velocity 4.x must be a separately versioned/runtime-targeted artifact if added; the Java 21 Paper bytecode baseline must not be assumed to apply to it.
- Gradle 9.9.3 works on Java 25 and can use a discovered Java 21 toolchain. Both JDKs were found and their `java`/`javac` versions checked directly.
- pnpm `12.23.0`, Node `26.13.1`, Git `2.56.1`, Docker `29.9.3`, and Docker Compose `5.7.0` are installed. PostgreSQL and Redis are not needed in Phase 0.

## Official references checked 2026-11-29

- Paper runtime matrix and build instructions: <https://docs.papermc.io/paper/getting-started/>
- Paper Gradle/Kotlin DSL setup and API coordinate conventions: <https://docs.papermc.io/paper/dev/project-setup/>
- Folia support requirements and scheduler guidance: <https://docs.papermc.io/paper/dev/folia-support/>
- PaperMC downloads service/API: <https://docs.papermc.io/misc/downloads-service/>
- Velocity Java runtime requirement: <https://docs.papermc.io/velocity/getting-started/>
- Leaf downloads and build list: <https://leafmc.one/en/download/1.21.11>
- Leaf official download API: <https://dl.leafmc.one/swagger-ui/index.html>
- Folia stable build API: <https://fill.papermc.io/v3/projects/folia/versions/1.21.11/builds>
- Gradle Java compatibility: <https://docs.gradle.org/current/userguide/compatibility.html>
- pnpm installation and Node compatibility: <https://pnpm.io/installation>

## Runtime compatibility matrix

| Target | Exact runtime / API | Java used | Phase 0 result |
|---|---|---|---|
| Leaf primary local runtime | Leaf 1.21.11 build 185 (stable) | Temurin 25.0.5+8 | Passed minimal Vaelith startup, command, localhost listener, and graceful shutdown smoke |
| Folia | Folia 1.21.11 build 14 (stable) | Temurin 25.0.5+8 | Passed the same limited-scope smoke with `folia-supported: true`; no world/region/entity operations exist in this plugin |
| Paper API compilation baseline | `io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT` | Java 21 toolchain; emitted class major version 65 | Build passed; Paper server smoke not run (reserved for later upstream compatibility testing) |
| Velocity | Reserved | Not provisioned | Out of Phase 0 scope |

### Actual smoke results — 2026-11-29

- Build: `.\scripts\dev\Build-Vaelith.ps1` — passed. Gradle `test` has no test sources. The built artifact compiles to Java 21 bytecode (class major version 65) and includes `folia-supported: true`.
- Leaf: build 185 initialized on Java 25.0.5+8; Vaelith logged `Vaelith 0.1.0-SNAPSHOT enabled.` The local RCON `/vaelith` command returned `Vaelith 0.1.0-SNAPSHOT is running.` Graceful RCON `stop` logged `Vaelith disabled.`, saved worlds, exited, and closed both listeners. Final repeat startup completed in 14.140 seconds.
- Folia: build 14 initialized on Java 25.0.5+8; Vaelith enabled, RCON `/vaelith` returned `Vaelith 0.1.0-SNAPSHOT is running.`, and graceful `stop` logged plugin disable and world saves. Startup completed in 25.838 seconds.
- During both runs, Minecraft and RCON bound only to `127.0.0.1`: Leaf ports 25565/25575 and Folia ports 25566/25576. After shutdown, no listeners remained on those ports.
- Log scan found no `ERROR`, Java exception, or `Caused by` entries. Warnings were environmental/upstream: server's administrative/root-user warning, unavailable advanced terminal features, and JOML's Java 25 `sun.misc.Unsafe` deprecation warning. No Vaelith warning or exception appeared.
- Leaf's bundled spark profiler reported that async-profiler is unsupported on Windows/amd64 and fell back to its built-in Java profiler.
- Both generated RCON passwords remain only in ignored local `server.properties`; those files and all server runtime files are absent from Git. Passwords were not logged or printed.
- EULAs were already manually accepted by the human (`eula=true` in both ignored local files); the agent did not accept them.

### Local server provisioning record

Provisioned 2026-11-29 using official metadata/download endpoints:

- Leaf 1.21.11 stable build 185, JAR `leaf-1.21.11-185.jar`, published 2026-11-25. Official SHA-256: `770de08e38a207e814be0154fd0bea6606b301581338a113bcfc989765977432`. Local download hash and size verification are recorded in the ignored `development/leaf/build-verification.txt`.
- Folia 1.21.11 stable build 14, JAR `folia-1.21.11-14.jar`, published 2026-02-22. Official SHA-256: `f52c408490a0225611e67907a3ca19f7e6da2c6bc899e715d5f46844e7103c39`. Local download hash and size verification are recorded in the ignored `development/folia/build-verification.txt`.
- Both are configured for localhost-only game listeners (Leaf `127.0.0.1:25565`; Folia `127.0.0.1:25566`) and local RCON. The provisioner initially writes `eula=false`; after the human accepted the EULA, both local files were set to `eula=true` and the servers were started sequentially.

## Open project prerequisites

- Select and document the project license before public artifact distribution.
- Reconcile the Java 21 bytecode baseline with current server runtime requirements; Java bytecode compatibility does not guarantee server/plugin compatibility.
- Phase 1 implements `VaelithScheduler` and was approved on 2026-11-30 after Leaf/Folia player checks. The explicitly deferred independent-region, real-server in-flight shutdown, and upstream Paper checks are tracked in `docs/COMPATIBILITY.md`; require concurrency evidence before approving dependent gameplay features and complete all three before production release. Re-audit Folia safety whenever behavior expands.
- Re-verify Paper/Folia and Velocity versions when implementation targets advance; documentation and available builds change over time.
