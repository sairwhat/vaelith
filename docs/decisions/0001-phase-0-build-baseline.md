# ADR 0001 — Phase 0 build baseline

Status: accepted
Date: 2026-11-29

## Context and evidence

Phase 0 needs a minimal Java 21-compatible Paper plugin build. The official Paper setup guide documents the `1.21.11-R0.1-SNAPSHOT` API coordinate for versions before 26.1 and the current Paper guide distinguishes a Java 25 runtime requirement from the Java 21 recommended version for 1.20–1.21.11. Current Velocity documentation requires Java 25. Gradle 9.9.3 supports running on Java 25 and Java 21 toolchains.

## Options considered

- Use system Java 25 for both plugin compilation and runtime.
- Pin a Java 21 compiler toolchain and Java 21 bytecode; document Java 25 as the current Paper/Velocity runtime requirement.
- Add a Velocity module or extra Java target now.

## Decision and rationale

For this phase, compile the Paper plugin to Java 21 bytecode using a Java 21 toolchain. Pin Gradle 9.9.3 and the Paper API coordinate. Keep the Velocity artifact out of scope. This separates the stated Minecraft bytecode baseline from the currently documented server runtime requirement without introducing future modules.

The Paper API coordinate is a snapshot because that is the upstream coordinate for this game version; it is not a reproducible API artifact pin. Record this limitation and re-verify on dependency refresh.

## Consequences and failure modes

- A build requires a discoverable Java 21 JDK; system Gradle runtime may use Java 25.
- A successful compile does not prove Paper or Folia runtime compatibility.
- The command-only Phase 0 plugin declares Folia support after source audit and real Leaf/Folia smoke verification. This declaration does not cover later gameplay features; re-audit before adding stateful or scheduled work.
- Project licensing remains undecided; distribution is blocked pending license review.

## Validation / tests

See `docs/PHASE_0.md` and `docs/TESTING.md`. Human approval reference: explicit Phase 0 approval recorded in `docs/PHASE_0.md` on 2026-11-29.
