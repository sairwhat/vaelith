# ADR-0006: Authentication boundaries and session state

- Status: Proposed; Phase 4A review required
- Date: 2026-11-30
- Approval reference: None; this ADR is not accepted and authorizes no production implementation.

## Context and evidence

Phase 3 provides scoped identity profiles and an online session lifecycle, but no authentication. Paper 1.21.11 distinguishes an async pre-login event after native online-mode Mojang authentication from the event's offline-mode firing. Velocity's public `PreLoginEvent` runs before Mojang authentication, while `PostLoginEvent` and `PlayerChooseInitialServerEvent` occur after proxy login. A join/profile lifecycle event is therefore not a universal auth result. See `docs/PHASE_4A.md`.

## Options considered

- Treat username, UUID shape, server configuration, or join as sufficient authentication evidence.
- Add local password checks only after Bukkit player join, without complete pre-auth isolation.
- Use native online-mode verification for premium-only deployments, plus a separate network proxy trust boundary for proxy deployments; keep hybrid behind an explicit protected auth flow.
- Add packet interception/NMS to build a pre-login challenge for standalone vanilla clients.

## Proposed decision

- Premium-only is the proposed secure default: native Paper/Folia online mode when standalone, or Velocity online mode for a network.
- A failed premium verification never falls back to offline mode. A player join, profile resolution, offline UUID, username, or cache hit does not mean authenticated.
- Authentication assurance and identity lookup are separate typed facts. Local-password success, Mojang verification, and proxy-origin evidence are never collapsed into a generic boolean.
- Pre-auth sessions have no gameplay, permissions, or unrestricted backend access. Missing/malformed evidence, unavailable dependencies, timeouts, stale callbacks, and bounded-queue saturation fail closed.
- Hybrid/local-password support remains unapproved until its vanilla-client credential transport and complete pre-auth isolation are proven secure.
- No NMS or packet-level implementation is selected. If public APIs prove insufficient, a separately authorized prototype must isolate and version-gate any lower-level adapter.

## Consequences and failure modes

- Identity lifecycle and authentication lifecycle require distinct events and API contracts; `SESSION_STARTED` must not be consumed as `AUTHENTICATED`.
- Local password verification needs a bounded asynchronous path and cannot run on Folia entity/region threads.
- Backend offline-mode operation behind a proxy needs an explicit proxy trust mechanism; `online-mode=false` alone is never evidence.
- A quarantine hole, unknown trust method, provider outage, or event-order ambiguity rejects or disconnects the session rather than granting a permissive fallback.
- This does not select a Phase 4B feature set, credential schema, Argon2 library/parameters, or exact challenge UX.

## Validation / tests

Phase 4A reviewed official Paper/Velocity API contracts and ran a configuration-only Velocity 4.3.1 loopback startup smoke. It did not test a player login, Mojang auth failure, hybrid credential flow, Paper/Folia runtime, or forwarding handshake. Future validation is listed in `docs/PHASE_4A.md`.
