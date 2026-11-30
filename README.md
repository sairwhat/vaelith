# Vaelith

Vaelith is a plugin-first Minecraft management ecosystem for standalone servers and networks. Phases 0–3, Phase 4A, and Phase 4B.1 are approved. Phase 4B.1 authentication contracts are not active in gameplay. Phase 4B.2 is authorized as an isolated proxy-assertion feasibility prototype; production authentication integration and all later phases remain gated.

## Start here

1. Read `AGENTS.md`, `docs/VISION.md`, `docs/DECISIONS.md`, and `docs/ROADMAP.md`.
2. Read relevant architecture, security, storage, protocol, and module specifications before implementing a phase.
3. Resolve only decisions needed for the authorized phase; document them in `docs/decisions/`.
4. Run and record acceptance tests. Obtain human approval before advancing phases.

Planning documents distinguish approved direction from proposed details and unverified targets. No Minecraft server binaries, EULA acceptance, credentials, or runtime data are committed.

## Build and test

Build the Paper plugin with `.\gradlew.bat clean build`. Gradle uses the Java 21 toolchain for Java 21 bytecode; the server runtime requirements are documented in `docs/PHASE_0.md`. The root pnpm workspace pins its package manager version and keeps shared, language-neutral schemas under `packages/protocol/`.

To build the JavaScript workspace, run `pnpm install --frozen-lockfile`. See `docs/TESTING.md` for runtime smoke-test setup; no server binary is included.

Leaf 1.21.11 is the primary local development runtime. Provisioned server binaries and runtime data are local-only; setup and scripts are documented in [`development/README.md`](development/README.md).
