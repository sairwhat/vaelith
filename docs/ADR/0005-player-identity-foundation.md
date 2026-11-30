# ADR-0005: Player identity and session foundation

- Status: Accepted with amendment by human approval on 2026-11-30
- Date: 2026-11-30

## Context

Phase 3 needs persistent player profiles and a Folia-safe online-session lifecycle without implementing authentication, account linking, or authorization. Names and UUID values are not by themselves proof of premium or proxy verification. Identity records must be isolated by tenant and network and must not be merged automatically.

## Decision

- Generate an immutable internal Vaelith Player ID as a random UUID. It is independent from usernames and all external UUIDs.
- Resolve only by an exact provider-scoped external UUID inside an exact network-global `StorageScope`, including tenant and network. Do not resolve ownership by current or historical username. Do not merge identities across providers or namespaces.
- Separate canonical identity provider, authentication method, and assurance source. A verified Minecraft account always resolves under canonical provider `MOJANG`, method `MOJANG_SESSION`, and either source `NATIVE_SERVER` or `TRUSTED_VELOCITY`. The exact provider UUID and tenant/network scope—not the source—select the Vaelith Player ID.
- Offline-mode profile observations remain provider `OFFLINE`, method `NONE`, source `UNVERIFIED_OFFLINE`, and unverified. UUID shape or existence never changes this classification.
- Retain `TRUSTED_PROXY` only to read existing legacy mappings. Do not silently upgrade, merge, or remap them to `MOJANG`; any collision, deployment-scope change, or migration requires an explicit reviewed operation.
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
- A server in offline mode can provide profile continuity but cannot prove account control. Changing from offline or legacy proxy identity to premium creates a distinct canonical mapping/profile unless an explicit proof-based linking workflow is separately approved.
- Profile reads and session readiness are asynchronous. Callers must not block tick or region threads. Disconnecting during loading invalidates the session even though an already submitted database transaction may finish persisting the observed profile.
- Identity readiness (`SESSION_STARTED`) means only that the provider-scoped profile was resolved and the local session was activated. It is not a fresh authentication result, a permission grant, or proof that a later caller-created value is trustworthy.
- The lifecycle event API is internal and not a versioned extension contract.
- Database migrations are additive and versioned for SQLite and PostgreSQL. Existing records are not renamed, merged, or deleted.

## Security and validation

- Validate all external IDs, names, namespace values, preference keys, values, list limits, and provenance/provider combinations before persistence.
- Bind scope and identity values as JDBC parameters. Names are data only; never use them as identity keys or authorization input.
- Test provider separation, trusted-proxy non-acceptance, exact tenant/network isolation, concurrency, reconnect races, storage failure, migration repeatability, and shutdown cleanup against both supported database providers.

## Phase 4A approval and Phase 4B.1 implementation

Phase 3 implementation approval did not itself accept this architecture. The human later accepted ADR-0005 with the amendments below as part of Phase 4A approval on 2026-11-30.

- The current Bukkit adapter's `MOJANG` classification is grounded in a standalone server's online-mode login. A Paper-derived backend behind Velocity is intentionally offline-mode, so that backend setting cannot establish per-player Mojang authentication.
- `SESSION_STARTED` remains profile persistence/session lifecycle only. It must never be upgraded to `AUTHENTICATED`, used as a permission grant, or treated as proof because the player joined or resolved an identity.
- Legacy `TRUSTED_PROXY` is only a stored mapping and is never current proof. Before a backend emits canonical `MOJANG` evidence with `TRUSTED_VELOCITY` assurance, the proxy path must provide a verified, session-scoped source, exact network/backend audience, replay and expiry policy, key rotation, and fail-closed behavior. A modern-forwarding MAC alone is not a Vaelith authentication assertion.
- Phase 4A's isolated Velocity 4.3.1 prototypes verified modern forwarding to temporary Leaf 1.21.11 build 185 and Folia build 14 backends, rejection of direct backend connections, and rejection of a mismatched Leaf forwarding secret. These fake/offline-client tests do not prove Mojang authentication. The coordinated online-mode client result is tracked in `docs/PHASE_4A.md`.
- The Phase 4B.1 API separates `IdentityProvider`, `AuthenticationMethod`, and `AssuranceSource`. Identity lifecycle values now expose method/source instead of the overloaded `VerificationProvenance`.
- Migration V2 creates `vaelith_player_identity_evidence` additively, copies canonical `MOJANG` and `OFFLINE` mappings without changing profile/player IDs, and leaves the original V1 table and every legacy `TRUSTED_PROXY` mapping untouched. Legacy proxy rows remain readable as `LEGACY_TRUSTED_PROXY`; they are not copied into the canonical table.
- Both native and verified-proxy evidence resolve the same canonical `MOJANG` UUID and exact scope. The latest accepted observation may update the mapping's method/source metadata, but source is not part of the canonical identity key.
- Any future identity/provenance API change should be additive or explicitly versioned. Offline continuity remains unverified and cannot be silently linked to a premium identity.

The Phase 4B.1 code was approved by the human on 2026-11-30 after the follow-up migration, identity-scope, restricted-evidence, and SQLite loader checks recorded in `docs/PHASE_4B1.md`. It does not register or activate `AuthService` in normal gameplay. Phase 4B.2 is separately authorized for an isolated feasibility prototype only.
