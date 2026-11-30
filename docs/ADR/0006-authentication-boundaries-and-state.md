# ADR-0006: Authentication boundaries and session state

- Status: Accepted by human approval on 2026-11-30
- Date: 2026-11-30
- Approval reference: Human Phase 4A approval on 2026-11-30. Phase 4B.1 was separately approved on 2026-11-30; Phase 4B.2 was separately authorized for an isolated feasibility prototype. Later subphases are not authorized.

## Context and evidence

Phase 3 provides scoped identity profiles and an online session lifecycle, but no authentication. Paper 1.21.11 distinguishes an async pre-login event after native online-mode Mojang authentication from the event's offline-mode firing. Velocity's public `PreLoginEvent` runs before Mojang authentication, while `PostLoginEvent` and `PlayerChooseInitialServerEvent` occur after proxy login. A join/profile lifecycle event is therefore not a universal auth result. See `docs/PHASE_4A.md`.

## Options considered

- Treat username, UUID shape, server configuration, or join as sufficient authentication evidence.
- Add local password checks only after Bukkit player join, without complete pre-auth isolation.
- Use native online-mode verification for premium-only deployments, plus a separate network proxy trust boundary for proxy deployments; keep hybrid behind an explicit protected auth flow.
- Add packet interception/NMS to build a pre-login challenge for standalone vanilla clients.

## Accepted decision

- Premium-only is the approved secure default: native Paper/Folia online mode when standalone, or Velocity online mode for a network.
- A failed premium verification never falls back to offline mode. A player join, profile resolution, offline UUID, username, or cache hit does not mean authenticated.
- Canonical identity provider, authentication method, and assurance source are separate typed facts. Verified native and verified Velocity Mojang sessions use the same canonical `MOJANG` identity and `MOJANG_SESSION` method, with distinct `NATIVE_SERVER` or `TRUSTED_VELOCITY` assurance sources.
- `VerifiedLoginEvidence` has restricted construction and no caller-settable verified flag. A Velocity factory is reserved for the future verified assertion adapter and is not a production verifier.
- `AuthService` owns ephemeral authentication sessions, opaque generation-fenced tokens, bounded capacity, expiration, revocation, and fail-closed cleanup. Identity readiness, authentication, and authorization remain distinct.
- A new verified Mojang identity may create its own exact scoped Vaelith profile. It never auto-links another account.
- Pre-auth sessions have no gameplay, permissions, or unrestricted backend access. Missing/malformed evidence, unavailable dependencies, timeouts, stale callbacks, and bounded-queue saturation fail closed.
- Local-password, Argon2id, recovery, and hybrid login are excluded from Phase 4B.1 and 4B.2 implementation until separately authorized. Hybrid remains a long-term product requirement under ADR-0008.
- No NMS or packet-level implementation is selected. If public APIs prove insufficient, a separately authorized prototype must isolate and version-gate any lower-level adapter.

## Consequences and failure modes

- Identity lifecycle and authentication lifecycle require distinct events and API contracts; `SESSION_STARTED` must not be consumed as `AUTHENTICATED`.
- Local password verification needs a bounded asynchronous path and cannot run on Folia entity/region threads.
- Backend offline-mode operation behind a proxy needs an explicit proxy trust mechanism; `online-mode=false` alone is never evidence.
- A quarantine hole, unknown trust method, provider outage, or event-order ambiguity rejects or disconnects the session rather than granting a permissive fallback.
- The approved Phase 4B direction is premium-only; its subphases are separately gated. No credential schema, Argon2 library/parameters, or hybrid challenge UX is selected.

## Validation / tests

Phase 4A reviewed official Paper/Velocity API contracts and ran isolated loopback prototypes. A disposable Velocity `PreLoginEvent` fixture selected forced-offline mode for one synthetic connection and forced-online mode rejected a fake client without a premium session. Modern forwarding with an offline protocol fixture reached temporary Leaf 1.21.11 build 185 and Folia build 14 backends; direct backend attempts were denied on both, and a mismatched Leaf secret was denied. These do not prove Mojang authentication or safe hybrid login.

A separate globally-offline Velocity attempt with the same protocol fixture did not reach `PostLoginEvent`; its cause was not established and it is not counted as a passing result. The coordinated real-client test on a separate online-mode loopback proxy recorded `Player.isOnlineMode()==true`; the proxy connected to Leaf and the human confirmed reaching the isolated test world. This is one successful premium login/forwarding observation, not a hybrid credential result or general compatibility claim. No password, hybrid quarantine, or production auth behavior was implemented. Full acceptance criteria and remaining runtime tests are listed in `docs/PHASE_4A.md`.

## Phase 4B.1 implementation boundary

- The internal `AuthServiceImpl` is not registered in `PlayerIdentityModule` or wired to gameplay. Existing join/session behavior is unchanged.
- Authentication resolves or creates the canonical profile through `PlayerIdentityService.resolveIdentity`, which performs no identity-session activation or lifecycle event.
- Session tokens are valid only in the current process and generation. End, explicit revocation, expiry, reconnect supersession, scheduler/storage failure, or service shutdown invalidates them; sessions are never persisted.
- Phase 4B.2 proxy assertion feasibility is authorized as a prototype only. Modern forwarding alone is never accepted as premium authentication, and production use remains gated on a successful feasibility review and separate approval.
