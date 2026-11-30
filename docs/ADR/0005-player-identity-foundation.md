# ADR-0005: Player identity and session foundation

- Status: Proposed; Phase 3 implementation approved on 2026-11-30, architectural approval pending
- Date: 2026-11-30

## Context

Phase 3 needs persistent player profiles and a Folia-safe online-session lifecycle without implementing authentication, account linking, or authorization. Names and UUID values are not by themselves proof of premium or proxy verification. Identity records must be isolated by tenant and network and must not be merged automatically.

## Decision

- Generate an immutable internal Vaelith Player ID as a random UUID. It is independent from usernames and all external UUIDs.
- Resolve only by an exact provider-scoped external UUID inside an exact network-global `StorageScope`, including tenant and network. Do not resolve ownership by current or historical username. Do not merge identities across providers or namespaces.
- Store the provider and verification provenance separately. The Bukkit adapter labels a session `MOJANG` only when the server reports online-mode authentication; offline-mode profile IDs are explicitly `OFFLINE` and unverified. UUID shape or existence never changes this classification.
- Do not consume proxy-forwarded identity as trusted. The schema can represent `TRUSTED_PROXY` provenance, but Phase 3 has no trusted-forwarding verifier and creates no trusted-proxy assertions. Offline-mode server identities remain unverified and are not authorization credentials.
- Keep current username on the profile and record the initial name and each strictly newer name change in per-player history. Repeated observations of the unchanged name do not create duplicate history rows. Username-history rows have no global uniqueness constraint and never establish ownership.
- Create a profile and its first identity mapping in one storage transaction with a scoped unique constraint. Resolve concurrent create races to the winning mapping; do not leave orphan profiles.
- Store timestamps as UTC epoch microseconds. Advance last-seen and username state only for a strictly newer observation so an older asynchronous join in one process cannot overwrite a newer reconnect. Multi-server ordering still depends on host clocks; this phase does not introduce a distributed clock or sequencing service.
- Use bounded profile caching and a thread-safe, capacity-limited in-memory session registry. Session tokens reject stale asynchronous results after disconnect, reconnect, or shutdown. JDBC remains on the existing bounded storage executor; Bukkit callbacks return through `VaelithScheduler`. Cache contents are process-local and may be stale for up to the configured two-minute cache TTL when another server changes a shared profile.
- Fence asynchronous profile-read cache writes with a cache generation. A successful local identity resolution invalidates older in-flight reads before caching its committed profile, so a delayed pre-update read cannot repopulate stale local data.
- Store preferences as bounded-key, bounded-value strings scoped to the same player namespace. This is an extensible preference store, not a credential or authorization store.
- Emit immutable identity/session lifecycle events on the owning player context. Events do not contain a Bukkit `Player` object and make no authentication claim. The session-start notification is emitted after profile persistence and owner-thread revalidation; a disconnect before that handoff suppresses the start notification.
- On plugin shutdown, clear active session indexes and invalidate pending session completions without trying to emit per-player `SESSION_ENDED` events from a thread that is not guaranteed to own those players. Consumers must also clean up on plugin disable; `SESSION_ENDED` is guaranteed for normal quit of an active session, not server shutdown.

## Alternatives and non-goals

- Username lookup or a unique username constraint was rejected because names change and historical names can be reassigned.
- UUID-format heuristics were rejected because they cannot prove who issued or verified an identifier.
- Automatic premium/offline/proxy account merging and authentication are out of scope. Offline identities are explicitly unverified; they must not grant privileges. Trusted proxy identity requires a future provenance-verifying adapter.
- A new ORM, cache framework, or custom executor was rejected; reuse Flyway, `StorageService`, the existing scheduler, and a small bounded in-process cache.

## Consequences

- One network may share profiles across servers by using the same tenant/network namespace and authoritative PostgreSQL. Separate networks must use distinct namespace IDs; standalone SQLite databases remain physically isolated.
- A server in offline mode can provide profile continuity but cannot prove account control. Changing from offline to premium identity creates a separate profile until a separately approved, proof-based linking workflow exists.
- Profile reads and session readiness are asynchronous. Callers must not block tick or region threads. Disconnecting during loading invalidates the session even though an already submitted database transaction may finish persisting the observed profile.
- Identity readiness (`SESSION_STARTED`) means only that the provider-scoped profile was resolved and the local session was activated. It is not a fresh authentication result, a permission grant, or proof that a later caller-created value is trustworthy.
- The lifecycle event API is internal and not a versioned extension contract.
- Database migrations are additive and versioned for SQLite and PostgreSQL. Existing records are not renamed, merged, or deleted.

## Security and validation

- Validate all external IDs, names, namespace values, preference keys, values, list limits, and provenance/provider combinations before persistence.
- Bind scope and identity values as JDBC parameters. Names are data only; never use them as identity keys or authorization input.
- Test provider separation, trusted-proxy non-acceptance, exact tenant/network isolation, concurrency, reconnect races, storage failure, migration repeatability, and shutdown cleanup against both supported database providers.

## Phase 4A authentication review

ADR-0005 remains **proposed**; Phase 3 implementation approval did not accept this architecture.

- The current Bukkit adapter's `MOJANG` classification is grounded in a standalone server's online-mode login. A Paper-derived backend behind Velocity is intentionally offline-mode, so that backend setting cannot establish per-player Mojang authentication.
- `SESSION_STARTED` remains profile persistence/session lifecycle only. It must never be upgraded to `AUTHENTICATED`, used as a permission grant, or treated as proof because the player joined or resolved an identity.
- A `TRUSTED_PROXY` enum is only a representation. Before a backend emits that provenance, Phase 4B must identify a verified, session-scoped source, exact network/backend audience, replay and expiry policy, key rotation, and fail-closed behavior. A modern-forwarding MAC alone is not a Vaelith local-auth assertion.
- Phase 4A's isolated Velocity 4.3.1 prototypes verified modern forwarding to temporary Leaf 1.21.11 build 185 and Folia build 14 backends, rejection of direct backend connections, and rejection of a mismatched Leaf forwarding secret. These fake/offline-client tests do not prove Mojang authentication. The coordinated online-mode client result is tracked in `docs/PHASE_4A.md`.
- Any later identity/provenance API change should be additive or explicitly versioned. Offline profile continuity remains unverified and cannot be silently linked to a premium identity.
