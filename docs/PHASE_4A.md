# Phase 4A — Authentication Architecture and Feasibility

**Status:** Awaiting human approval; not approved.
**Branch:** `feature/phase-4a-auth-architecture`
**Authorization:** Architecture research, official API/source review, and isolated local feasibility prototypes only.
**Not authorized:** Production authentication, credential storage/migration, account linking or merging, permissions, website login, or Phase 4B.

## Scope and outcome

Phase 4A evaluates the six platform/deployment scenarios below and records candidate architecture, trust boundaries, failure behavior, schema, threats, compatibility evidence, ADR-0005 review, and Phase 4B prerequisites. It does not change the existing Leaf/Folia authentication configuration or identity data. No Microsoft account credentials or tokens were requested or used.

Current recommendation:

- Keep premium-only authentication as the secure default. For a standalone server, rely on native Paper/Folia online-mode authentication. For a network, authenticate at Velocity and use Velocity modern forwarding plus backend network isolation.
- Do not treat a Bukkit join, an offline UUID, a username, a proxy connection, or a `TRUSTED_PROXY` enum as authentication evidence. Authentication and authorization remain separate.
- Hybrid local-password support remains a candidate, not an approved feature. A vanilla client normally submits a password only after completing a game login (for example, as a command). In offline mode that client-to-proxy/backend connection does not provide confidentiality. A complete quarantine and protected credential channel are not yet demonstrated.
- Do not use legacy BungeeCord forwarding as a Vaelith identity trust source. Prefer modern forwarding; its MAC protects forwarded profile data but is not transport encryption and does not carry a local-password-authenticated state.

No production auth code, dependencies, credential schema, migrations, or backend forwarding configuration were added in Phase 4A. Local Velocity runtime files remain ignored by Git.

## Six-scenario feasibility matrix

| ID | Scenario | Public contract / candidate flow | Result and fail-closed requirements |
|---|---|---|---|
| S1 | Standalone Paper, `online-mode=true`, premium-only | Paper's `AsyncPlayerPreLoginEvent` is asynchronous and documented as firing after successful Mojang authentication. It also fires when the server is in offline mode, so the event alone is not proof; use native online-mode configuration and the validated login result. Failed native verification must deny login, never retry as offline. | **Best-supported standalone route.** The public API can reject pre-login, but no Paper server was run in Phase 4A. Real Paper startup/login/failure testing remains required. |
| S2 | Standalone Folia, `online-mode=true`, premium-only | Same native login trust boundary as S1. The auth decision is independent of region ownership; any player mutation or result handoff after login must use `VaelithScheduler` and the player's entity scheduler. | **Plausible, not auth-runtime-tested.** Preserve the open two-player independent-region and real in-flight shutdown gates; test disconnect, entity retirement, config/provider outage, and restart. |
| S3 | Standalone Paper, `online-mode=false`, hybrid local passwords | Bukkit/Paper offers pre-login allow/deny events, but the inspected contracts do not expose a vanilla-client username/password challenge before game login. Paper's experimental `AsyncPlayerSpawnLocationEvent` runs while the client is in configuration and allows choosing a spawn location, but it is not an authentication protocol or a complete interaction-isolation guarantee. | **Not proven secure.** A post-login quarantine would need to suppress every gameplay, command, chat, inventory, world-data, plugin, and privilege path until verified. Offline-mode chat is not confidential; an exposed password command is unacceptable without an independently protected channel. |
| S4 | Standalone Folia, `online-mode=false`, hybrid local passwords | Same protocol limitation as S3, plus Folia's region/entity ownership and concurrent-session requirements. A global mutable “pre-auth” flag is not a substitute for per-session, owner-safe enforcement. | **Not proven secure or Folia-safe.** Requires a protocol fixture, bounded async credential work, complete quarantine tests, and real multi-region Folia verification before reconsideration. |
| S5 | Velocity, online-mode premium authentication, modern forwarding to Paper-derived backend | Velocity authenticates the client when proxy `online-mode=true`. Its public `Player.isOnlineMode()` contract reports whether a player was authenticated with Mojang. `PostLoginEvent` and `PlayerChooseInitialServerEvent` run after proxy login; `ServerPreConnectEvent` can gate each backend connection. Paper's documented modern-forwarding setup requires the secret and the proxy online-mode setting to match. | **Recommended network direction; only API/config feasible so far.** Use modern forwarding and firewall/loopback backend isolation. No backend settings were changed and no client/backend login was exercised. Paper docs do not certify Folia/Leaf here; test each runtime. |
| S6 | Velocity hybrid/offline ingress with an auth lobby and protected backends | `PreLoginEvent` fires before Mojang auth (or before an offline-mode proxy connection is established). `LoginPhaseConnection` supports login plugin messages, but a vanilla client has no Vaelith login form for such a message. After login, Velocity can select a restricted auth lobby and gate later backend switches; its public command API can register proxy commands. | **Design only; credential confidentiality is unresolved.** Never force offline mode as a fallback after failed premium verification. Never route an unverified connection to gameplay. A vanilla `/login` password over offline-mode Minecraft transport is observable on the network; an isolated auth lobby and modern forwarding do not encrypt that client link. Require a protected transport or a different credential UX before approval. |

### API boundary observations

- Paper 1.21.11 documents `AsyncPlayerPreLoginEvent` as firing after the server successfully completes Mojang authentication and explicitly notes that it fires in offline mode too. `PlayerLoginEvent` has been deprecated since 1.21.6; its Javadoc directs plugins to `PlayerConnectionValidateLoginEvent` for pre-login checks.
- `PlayerConnectionValidateLoginEvent` can allow or reject a connection, but since 1.21.7 its connection may be either `PlayerLoginConnection` or `PlayerConfigurationConnection`; Paper says these underlying connection types are not guaranteed stable across versions. Calling `allow()` skips login validation checks and is not a credential verifier.
- `PlayerLoginConnection.getAuthenticatedProfile()` may be null depending on the login stage; `getUnsafeProfile()` is explicitly the requested, unauthenticated profile. A requested profile/UUID is not proof.
- Paper's `AsyncPlayerSpawnLocationEvent` keeps the client in configuration until handlers return and the spawn is loaded, but the event is marked experimental. It may be investigated as one part of a sealed spawn design; it cannot alone enforce a complete pre-auth boundary.
- Velocity `PreLoginEvent` is explicitly before Mojang authentication. Its API can allow, deny, or force online/offline mode for a connection. Therefore an event listener must not interpret its username or optional UUID as verified, and an automatic online-to-offline fallback is prohibited.
- Velocity `LoginPhaseConnection.sendLoginPluginMessage` can request login-phase responses, but only a client that understands the plugin message can provide a useful response. It is not a vanilla password prompt.
- Velocity `PostLoginEvent` fires after the player is fully initialized and before the first server is selected. `PlayerChooseInitialServerEvent` selects that server; `ServerPreConnectEvent` runs before every server connection. These are public hooks for an auth-lobby architecture, not proof that the lobby is isolated.
- Velocity's public `Player.isOnlineMode()` reports Mojang authentication for that proxy connection. This is a stronger session-level signal than inferring assurance from a backend's `online-mode` setting. A backend still needs an authenticated, scoped way to receive any required per-session assertion.
- Velocity's plugin-message documentation warns that a player can impersonate the proxy to the backend if messages are forwarded. Vaelith must consume/handle its reserved channel, validate source and payload, and never treat arbitrary client-originated messages as proxy authority.
- No NMS, packet interception, reflection, or version-dependent internal API is proposed as a production solution in this phase. If a future prototype requires one, isolate it behind a versioned compatibility adapter and seek separate approval.

## Proposed authentication and session state machine

This is a proposal for review, not an implemented contract:

```text
CONNECTED_UNTRUSTED
  -> TRANSPORT_AUTHENTICATED
  -> AUTH_ACCOUNT_LOCATED (lookup only; still untrusted)
  -> LOCAL_CREDENTIAL_PENDING -> LOCAL_CREDENTIAL_VERIFIED
  -> IDENTITY_RESOLVED
  -> AUTHENTICATED
  -> SESSION_ACTIVE
  -> ENDED / REVOKED

Any pre-auth state -> DENIED / CLOSED on invalid evidence, timeout,
queue saturation, unavailable required storage/provider, or policy failure.
```

- Native premium flow can proceed from `TRANSPORT_AUTHENTICATED` to exact provider-scoped identity resolution without a local password. A configured online-mode value alone is not a fresh session result on a proxy backend.
- Hybrid flow may locate a credential by an explicit local account handle, but that lookup does not authenticate the client or resolve a Vaelith player by Minecraft username. Password verification must succeed before assigning local-password assurance.
- Only a successful verifier may transition to `AUTHENTICATED`. Profile/session creation or `PlayerJoinEvent` remains an identity/lifecycle observation, never an auth signal.
- Authentication success is not authorization. Permission groups, OP, ranks, or account ownership are not granted by this state machine.
- Disconnect, reconnect, entity retirement, proxy shutdown, or a newer session invalidates the old session token. Do not emit stale success events after the player has left.
- All transitions are fail-closed. Invalid/missing/mismatched forwarding configuration, unknown auth method, unavailable required credential store, full bounded hash queue, timeout, stale callback, or unverified assertion cannot result in gameplay access.
- Limit the unauthenticated player to the auth boundary only. Do not broadcast join/player-list details, expose gameplay worlds or inventories, accept gameplay commands/plugin messages, or preserve auth state across reconnect/restart unless a separately reviewed session policy explicitly allows it.

## Provenance and trust specification

Authentication evidence must be explicit, session-bound, and separate from identity lookup:

| Evidence | What it proves | What it does not prove |
|---|---|---|
| Paper/Folia native online-mode login result | The platform completed its online-mode Mojang authentication for this connection, as defined by that platform's API. | That a later backend connection with `online-mode=false` performed authentication; permission or ownership of an unrelated Vaelith account. |
| Velocity `Player.isOnlineMode()==true` after login | Velocity reports that this particular proxy connection authenticated with Mojang. | That a backend received or verified this value; any local password; authorization. |
| Velocity modern forwarding MAC accepted by a backend configured with the matching secret | The forwarded profile payload came through a holder of the forwarding secret and was not modified without detection. | Encryption/confidentiality, per-player local-password authentication, safe direct backend reachability, or that an offline-mode Velocity session is Mojang-authenticated. |
| Local-password verifier success | The current connection supplied a password matching a locally stored verifier for the explicit local account. | Mojang account control, password transport confidentiality, or permission to use unrelated accounts. |
| Username, offline UUID, requested profile, legacy forwarding fields, or client plugin message | Untrusted input useful for display/routing or protocol handling. | Identity ownership, premium status, proxy authority, authentication, or privilege. |

Any future backend assertion must be versioned and audience-scoped (network and intended backend), bind a fresh proxy session ID/nonce, subject, method/assurance, issuer, issue/expiry times, and replay policy. It must be authenticated with a distinct, rotated secret or an equivalently reviewed trusted channel. Do not invent a generic boolean `verified` claim. Modern forwarding's shared secret is not automatically an application-authentication assertion, and a custom plugin message without source checks/MAC is not trusted.

For a premium-only proxy, a reviewed alternative may be to accept all sessions only from a proxy whose online-mode policy is fixed to true, whose per-connection policy never forces offline, whose backend is reachable only through the proxy, and whose modern-forwarding config is matched. If per-connection hybrid/offline login is later supported, this global assumption no longer establishes per-player assurance; a per-session assertion or isolated backend trust domain is required.

## Threat model and mandatory controls

| Threat | Required control / failure behavior |
|---|---|
| Offline client spoofs premium username/UUID or claims a proxy identity | Ignore name/UUID shape as proof. Require native platform auth or a verified modern-forwarding/proxy assertion. Do not fall back after premium authentication fails. |
| Attacker bypasses Velocity and connects directly to offline-mode backend | Bind backend to loopback or a private proxy-only interface; enforce OS/cloud firewall. Modern forwarding is a second layer, not a firewall replacement. Fail startup/acceptance if backend exposure is unresolved. |
| Legacy forwarding spoofing | Do not treat legacy BungeeCord fields or `online-mode=false` as trusted provenance. Modern forwarding only for approved proxy trust. BungeeGuard remains a weaker legacy compatibility option, not the preferred Vaelith trust boundary. |
| Replay or forged app-level proxy assertion | Verify MAC/signature, issuer, audience, exact scope, one-time session nonce, bounded expiry and replay state; reject missing, malformed, expired, wrong-network, wrong-backend, duplicate, or unknown-version assertions. |
| Username collision, rename, account squat, or premium downgrade | Usernames are never Vaelith identity keys and never trigger automatic linking. Local credential handles are a separate scoped namespace. A known verified identity never enters offline fallback; conflict/uncertainty denies or uses an explicit proof-based flow. |
| Password brute force and Argon2 memory/CPU exhaustion | Edge and account/network rate limits before expensive hashing; bounded async worker count and queue; maximum input size; constant-time verifier comparison; generic errors; bounded session attempts; queue saturation denies, never runs hashing on a tick/region thread. Avoid permanent account lockout as a trivial denial-of-service vector. |
| Password exposed through chat, command logs, telemetry, packet capture, or plugin messages | Never log command arguments, chat payloads, verifier material, forwarding secrets, or assertions. Consume auth commands before forwarding. Offline-mode Minecraft transport is not confidential; require a separately protected client transport or do not offer remote hybrid passwords. |
| Pre-auth player uses gameplay, other backend, or another plugin's commands | Restrict to isolated auth lobby and allowlisted auth commands only; deny all gameplay actions, permissions, item/inventory interactions, plugin channels, server-switch attempts and broadcasts until authenticated. Treat missing gate or event-order ambiguity as deny. |
| Folia region race, reconnect, delayed hash/database callback, shutdown, or queue overload | Use immutable captured inputs, bounded async work, `VaelithScheduler`, owner-thread revalidation, session-generation tokens, cancellation on shutdown, and no locks across callbacks. Disconnect/stale token suppresses success. |
| Auth store/proxy/provider/config unavailable | Do not switch to SQLite, offline identity, username resolution, or a permissive mode. Deny new sessions; keep existing session/revocation policy explicit and bounded. |
| Secret leak or compromised trusted plugin/proxy | Keep forwarding/assertion secrets out of Git/config logs, restrict filesystem access, rotate/revoke, minimize trust, isolate backend. In-process plugins are trusted code, not a sandbox; a compromised proxy can assert false identity. |

`Velocity modern forwarding` supplies message integrity, not confidentiality. The proxy-to-backend network also needs firewall/loopback isolation; the client-to-proxy login/password transport needs its own confidentiality decision. Do not log IP addresses or retain raw IP-based rate-limit data without a separately approved privacy/retention policy.

## Proposed persistence model (not implemented)

No Phase 4A migration was created. A later design should consider additive, SQLite/PostgreSQL-tested tables and explicit scoped uniqueness:

- `auth_principals`: random internal auth-principal ID, tenant/network namespace, explicit local login handle (normalized for lookup), linked Vaelith player ID only through an explicit account-creation/proof flow, state and timestamps. A Minecraft username is not the handle by default and is never a Vaelith identity lookup key.
- `auth_credentials`: credential ID, scoped principal/profile foreign key, credential type, encoded PHC Argon2id verifier including algorithm/version/parameters/salt, credential revision, creation/change/disable timestamps, and revocation state. No plaintext password, reversible encryption, or raw client-supplied identity as authority.
- `auth_attempt_events` or bounded rate-limit state: outcome and time with privacy-minimized pseudonymous dimensions; no password, verifier, or raw IP. Exact retention and cross-proxy atomic limit semantics require a decision. Redis must not be sole authority for credentials or lockout/revocation.
- `auth_sessions` may remain in-memory and short-lived by default; if persistence is proposed, store revocation/version state only and invalidate all sessions on restart unless a separately reviewed cryptographic session design exists.
- Credentials and profile identity mappings are distinct records. Password success must not silently convert an `OFFLINE` mapping into `MOJANG` or `TRUSTED_PROXY`, merge identities, or attach a profile by name.
- Every uniqueness constraint, FK, query, and mutation must include the intended tenant/network scope. Migrations are additive, checksummed, repeatable, and tested against SQLite and PostgreSQL; no destructive schema edits or implicit fallback.

OWASP currently recommends Argon2id with at least 19 MiB, two iterations, and parallelism one. RFC 9106 recommends benchmarked memory/time settings and gives a memory-constrained Argon2id recommendation of 64 MiB, three iterations, and four lanes. These are references for Phase 4B benchmarking, not a selected Vaelith parameter set. The implementation/library, work factor, memory cap, queue concurrency, and PHC parser limits remain unselected. Full transitive-license review is required.

## Velocity architecture candidate

```text
Client
  -> Velocity public listener (native Mojang auth when premium-only)
  -> restricted auth lobby (only if a separately approved hybrid flow needs it)
  -> gameplay backend only after proxy-side session policy allows it

Velocity --modern forwarding + matched secret--> backend listener
Backend listener: loopback/private + firewall; no direct public route
Backend Vaelith: accept auth/provenance only from a reviewed session assertion
```

- Premium-only network: keep Velocity online mode enabled; never invoke `forceOfflineMode`; use modern forwarding and Paper's native Velocity proxy support. Backend `online-mode=false` is a transport consequence, not authentication evidence. `proxies.velocity.online-mode` must match the proxy setting.
- Hybrid candidate: if vanilla clients are supported, first complete online-mode proxy auth where required; route unauthenticated local-password users only to a restricted auth lobby using an explicit policy, never as a fallback after a premium failure. Velocity's command API can register a proxy command after login; its command arguments must be consumed and redacted before server forwarding or logging.
- A local password typed by a vanilla client over an offline-mode Minecraft link is observable. Modern forwarding does not fix that. Until a protected transport/client flow is selected and tested, remote hybrid login is a release blocker.
- Backend Vaelith cannot infer the per-player auth method from `server.getOnlineMode()` when running behind an offline-mode proxy. Do not trust a plugin message just because it used a custom channel; Velocity documents that clients can impersonate the proxy to a backend if messages are forwarded. Design and test a scoped, replay-resistant proxy assertion or a reviewed premium-only trust domain.
- Use a separate Java 25-capable Velocity companion artifact if selected. Velocity 4.3.1 requires Java 25, while the current Paper plugin targets Java 21 bytecode. Phase 4B must decide the proxy artifact bytecode/build baseline and dependency/licensing strategy before implementation.

## ADR-0005 review

ADR-0005 remains **proposed**. Phase 3 implementation approval did not approve the ADR's architectural decisions. Its current status line records that distinction.

Sound foundations to retain for review:

- Immutable Vaelith player IDs remain separate from provider UUIDs and names.
- Exact provider-plus-external-UUID lookup within a tenant/network namespace, no username identity lookup, no automatic merge, additive migrations, and explicit offline/unverified status prevent common account-takeover paths.
- The existing identity lifecycle is async, bounded, session-token fenced, and does not claim authorization.

Items that require an explicit ADR decision before or during Phase 4B:

1. Phase 3's Bukkit adapter derives `MOJANG` provenance from the server's online-mode configuration. On a backend behind Velocity, the backend is deliberately offline-mode. That configuration alone cannot express whether this particular proxy session was Mojang-authenticated, especially if any per-connection offline mode is allowed.
2. The schema can represent `TRUSTED_PROXY`, but Phase 3 deliberately has no verifier. A provider/provenance enum or a trusted network path is not itself a proof. Define the assertion source, matching config, cryptographic validation, replay boundary, lifetime, revocation and backend isolation before emitting a trusted-proxy auth event.
3. `SESSION_STARTED` means identity profile persistence and session activation only. It must remain distinct from `AUTHENTICATED`; consumers must not use join or identity readiness for premium status, password success, or permission grants.
4. The two-minute process-local profile cache and wall-clock ordering policy are not suitable for credential verification or revocation decisions. Authentication and local credential state need fresh, authoritative transactions or an explicitly reviewed bounded consistency policy.
5. The `OFFLINE` external UUID record is a profile continuity observation, not local-password proof. Password principal creation, username changes, verified premium mappings, and proof-based linking need separate model and migration rules.

No Phase 4A code changes modify those behaviors or mark ADR-0005 accepted.

## Prototype and verification record

- Provisioned official Velocity 4.3.1 build 45 from the PaperMC Fill API using `scripts/dev/Provision-Velocity.ps1`.
- Official metadata reports stable build 45, `SUPPORTED`, Java minimum 25, and download size 42,342,611 bytes. SHA-256 verified as `0844bcabdcdb4f5b875906fd4c3365bc1bb76918e42bc595ed88ad195258dd75`.
- The script extracted the default config from the verified JAR, changed the proxy bind to `127.0.0.1:25567`, selected `modern` forwarding and online mode, set the test backend to `127.0.0.1:25568`, and generated a 32-byte random forwarding secret. Secret value was not printed or committed. Git ignore checks confirmed the JAR, TOML and secret are ignored.
- The provisioner opts this local runtime out of bStats telemetry. The first short smoke used Velocity's generated default bStats config, which was enabled; no authentication data or client traffic was present. The local opt-out was applied before any later runtime use.
- Ran Velocity with Temurin 25.0.5+8 using the isolated config. Startup completed, the log reported `Listening on /127.0.0.1:25567`, and the proxy shut down cleanly via `end`.
- Official Velocity compatibility docs state 1.7.2–26.3, including target 1.21.11; official docs require Java 25. This verifies provenance and documented compatibility range, not a Vaelith client login.
- `javap -public` on the actual Velocity 4.3.1 JAR confirmed the public `PreLoginEvent`, `LoginPhaseConnection.sendLoginPluginMessage`, `PostLoginEvent`, `PlayerChooseInitialServerEvent`, `ServerPreConnectEvent`, and `Player.isOnlineMode()` contracts used in this analysis.
- No player login, Mojang verification, offline client, backend forwarding handshake, Paper/Folia backend configuration, password attempt, or auth assertion was tested. The proxy smoke is not end-to-end authentication/forwarding validation.
- Existing Leaf/Folia settings and identity records were not changed by this phase. No Paper server was provisioned; no Minecraft EULA was accepted on the user's behalf.
- No production Java code or new runtime dependency was added. The only executable addition is the reproducible local Velocity provisioner.

## Phase 4B recommendation and gates

Do not begin Phase 4B until Phase 4A is reviewed and separately approved. Before production implementation:

1. Review/accept or amend ADR-0005 separately; decide whether Phase 3 provenance and profile contracts need a backward-compatible migration.
2. Choose supported auth modes and a strict no-fallback policy. Decide whether hybrid is limited to a protected/private network, requires a tunnel/client, or is not supported for vanilla remote clients.
3. Select and license-review the Argon2 implementation; benchmark memory/time across Leaf, Paper, Folia, and Velocity hosts; prove bounded overload behavior without tick-thread hashing.
4. Approve local principal/handle semantics, credential schema, scoped uniqueness, transaction/rate-limit behavior, password revocation, data retention, and migration/recovery tests.
5. Decide whether network auth is proxy-authoritative, how session assurance reaches the backend, and how assertions are authenticated, replay-protected, rotated, scoped, and revoked.
6. Build disposable protocol fixtures for vanilla offline/hybrid login, direct-backend bypass, modern forwarding (valid/wrong/missing secret), reconnect/races, proxy/backend outage, and pre-auth isolation. Do not mutate production-like Leaf/Folia identity data for fixtures.
7. Run actual Paper 1.21.11, Leaf 1.21.11, Folia 1.21.11 (including two independent regions), and Velocity 4.3.1 end-to-end tests with localhost/private listeners. Complete existing Phase 1 compatibility gates before relying on Folia gameplay isolation.
8. Keep permissions, account linking/merging, web authentication, recovery, and production migration outside the first authentication implementation unless separately authorized.

## Official references reviewed (2026-11-30)

- [Paper 1.21.11 `AsyncPlayerPreLoginEvent`](https://jd.papermc.io/paper/1.21.11/org/bukkit/event/player/AsyncPlayerPreLoginEvent.html)
- [Paper 1.21.11 `PlayerConnectionValidateLoginEvent`](https://jd.papermc.io/paper/1.21.11/io/papermc/paper/event/connection/PlayerConnectionValidateLoginEvent.html), [`PlayerLoginConnection`](https://jd.papermc.io/paper/1.21.11/io/papermc/paper/connection/PlayerLoginConnection.html), and [`AsyncPlayerSpawnLocationEvent`](https://jd.papermc.io/paper/1.21.11/io/papermc/paper/event/player/AsyncPlayerSpawnLocationEvent.html)
- Velocity [`PreLoginEvent`](https://jd.papermc.io/velocity/com/velocitypowered/api/event/connection/PreLoginEvent.html), [`PostLoginEvent`](https://jd.papermc.io/velocity/com/velocitypowered/api/event/connection/PostLoginEvent.html), [`LoginPhaseConnection`](https://jd.papermc.io/velocity/com/velocitypowered/api/proxy/LoginPhaseConnection.html), [`Player.isOnlineMode`](https://jd.papermc.io/velocity/com/velocitypowered/api/proxy/Player.html), [`PlayerChooseInitialServerEvent`](https://jd.papermc.io/velocity/com/velocitypowered/api/event/player/PlayerChooseInitialServerEvent.html), [`ServerPreConnectEvent`](https://jd.papermc.io/velocity/com/velocitypowered/api/event/player/ServerPreConnectEvent.html), and [`PlayerChatEvent`](https://jd.papermc.io/velocity/com/velocitypowered/api/event/player/PlayerChatEvent.html)
- PaperMC [Velocity modern/legacy forwarding](https://docs.papermc.io/velocity/player-information-forwarding/), [backend security](https://docs.papermc.io/velocity/security/), [configuration](https://docs.papermc.io/velocity/configuration/), [server compatibility](https://docs.papermc.io/velocity/server-compatibility/), [Java/download guidance](https://docs.papermc.io/velocity/getting-started/), [command API](https://docs.papermc.io/velocity/dev/command-api/), and [plugin messaging](https://docs.papermc.io/velocity/dev/plugin-messaging/)
- PaperMC Fill API [Velocity supported versions and Java minimum](https://fill.papermc.io/v3/projects/velocity/versions) and [build 45 metadata](https://fill.papermc.io/v3/projects/velocity/versions/4.3.1/builds/45)
- [OWASP Password Storage Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html) and [RFC 9106: Argon2](https://www.rfc-editor.org/rfc/rfc9106.html)
