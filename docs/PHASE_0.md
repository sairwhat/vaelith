# Phase 0 — foundation and compatibility record

Status: awaiting approval (not manually approved).
Verified: 2026-11-29.

## Implemented baseline

- Paper API baseline: `1.21.11-R0.1-SNAPSHOT`, compile-only. Paper's current project setup documentation still describes the pre-26.1 API coordinate as a snapshot; it does not support pinning an individual API build using that coordinate. Re-evaluate the baseline and dependency when upgrading.
- Bytecode/toolchain: Java 21 (`options.release = 21`). IntelliJ-managed Temurin `21.0.13.1` is installed at `C:\Users\Admin\.jdks\temurin-21.0.13.1`; Temurin `25.0.5+8-LTS` is the system `JAVA_HOME`.
- Build: Gradle Wrapper `9.9.3` (pinned). Official Gradle compatibility documentation states Gradle 9.1+ runs on Java 25, and Gradle 8.4+ supports Java 21 toolchains.
- Gradle dependency versions are locked in `gradle.lockfile`; the Paper API snapshot artifact itself remains mutable upstream and cannot be pinned to a specific 1.21.11 build using Paper's documented coordinate.
- pnpm workspace: pnpm `12.23.0` pinned in root `package.json`; Node `26.13.1` satisfies current pnpm support. Shared schemas, when introduced, belong in `packages/protocol/`. No JS application or schema package is created in Phase 0.
- Paper API dependency is compile-only and no runtime libraries are bundled. No project license has been selected; do not redistribute until licensing is decided. No Minecraft server or proxy binary is included.

## Platform findings

- Paper's current getting-started guide states Paper requires Java 25 to run and lists Java 21 as recommended for Minecraft 1.20 through 1.21.11. The PaperMC downloads API returned Paper 1.21.11 stable build 132 (2026-05-11) and Folia 1.21.11 stable build 14 (2026-02-22) when checked. This repository targets Java 21 bytecode; use Java 25 for a Paper smoke server per the current runtime requirement.
- PaperMC lists Folia 1.21.11 as available. A listing does not establish plugin compatibility. The plugin intentionally omits `folia-supported: true`; scheduler ownership, real Folia testing, and shutdown behavior remain unverified and are Phase 1 work.
- Current Velocity documentation requires Java 25. Velocity 4.x must be a separately versioned/runtime-targeted artifact if added; the Java 21 Paper bytecode baseline must not be assumed to apply to it.
- Gradle 9.9.3 works on Java 25 and can use a discovered Java 21 toolchain. Both JDKs were found and their `java`/`javac` versions checked directly.
- pnpm `12.23.0`, Node `26.13.1`, Git `2.56.1`, Docker `29.9.3`, and Docker Compose `5.7.0` are installed. PostgreSQL and Redis are not needed in Phase 0.

## Official references checked 2026-11-29

- Paper runtime matrix and build instructions: <https://docs.papermc.io/paper/getting-started/>
- Paper Gradle/Kotlin DSL setup and API coordinate conventions: <https://docs.papermc.io/paper/dev/project-setup/>
- Folia support requirements and scheduler guidance: <https://docs.papermc.io/paper/dev/folia-support/>
- PaperMC downloads service/API: <https://docs.papermc.io/misc/downloads-service/>
- Velocity Java runtime requirement: <https://docs.papermc.io/velocity/getting-started/>
- Gradle Java compatibility: <https://docs.gradle.org/current/userguide/compatibility.html>
- pnpm installation and Node compatibility: <https://pnpm.io/installation>

## Runtime verification still required

The plugin's clean lifecycle and `/vaelith` command are build-verified only. No Paper/Folia/Velocity server was provisioned or launched in this phase, so Phase 0's manual server smoke acceptance remains outstanding. Before claiming platform support, a human must provision lawful server distributions outside the repository, accept the applicable EULA, and run the smoke checks in `docs/TESTING.md`. Record exact server build IDs, Java versions, startup/shutdown logs, and command output.

## Open project prerequisites

- Select and document the project license before public artifact distribution.
- Reconcile the Java 21 bytecode baseline with current server runtime requirements; Java bytecode compatibility does not guarantee server/plugin compatibility.
- Prototype the native Paper/Folia scheduler abstraction and validate thread ownership in Phase 1.
- Re-verify Paper/Folia and Velocity versions when implementation targets advance; documentation and available builds change over time.
