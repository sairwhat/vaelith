# Phase 4B.1 — Authentication Contracts

**Phase 4A:** Approved by the human on 2026-11-30; see ADR-0005 through ADR-0008.
**Phase 4B.1:** **Approved by the human on 2026-11-30** after the additional migration, identity, restricted-evidence, and SQLite loader checks recorded below.
**Phase 4B.2:** Approved on 2026-11-30 as an isolated feasibility prototype only; it does not authorize production proxy authentication. Mandatory runtime gates remain before any production Velocity approval.
**Runtime status:** Contracts and migration are implemented, but authentication is not registered or active in gameplay.

## Approved architecture

### Canonical identity and authentication facts

These are separate values and must not be collapsed into a boolean or a single “provenance” enum:

| Fact | Values in this phase | Meaning |
|---|---|---|
| `IdentityProvider` | `MOJANG`, `OFFLINE`; `TRUSTED_PROXY` is legacy-read-only | Namespace used to resolve the external identity UUID |
| `AuthenticationMethod` | `MOJANG_SESSION`, `NONE` | How the current identity was authenticated; `NONE` describes an unverified offline identity observation |
| `AssuranceSource` | `NATIVE_SERVER`, `TRUSTED_VELOCITY`, `UNVERIFIED_OFFLINE`, `LEGACY_TRUSTED_PROXY` | Which platform boundary supplied the evidence |

Both trusted premium routes use provider `MOJANG` and method `MOJANG_SESSION`. Their source is `NATIVE_SERVER` for successful native online-mode authentication or `TRUSTED_VELOCITY` only after a future assertion verifier succeeds. Source is not part of the identity key. The same exact Mojang UUID in the same tenant/network scope therefore resolves to the same Vaelith Player ID through either route.

This is canonical identity resolution, not account merging. `OFFLINE` and legacy `TRUSTED_PROXY` mappings are never promoted to `MOJANG`; an external-ID collision across those namespaces requires explicit review. Names remain display/history data only.

### Restricted evidence and service boundary

- `VerifiedLoginEvidence` has no public constructor or caller-settable `verified` flag. Internal factories are limited to native Mojang success and a future trusted Velocity assertion verifier.
- Evidence binds to a fresh platform `connectionId` and the exact external UUID. `AuthService` rejects evidence whose connection or subject does not equal the captured request.
- `AuthService.authenticate` resolves the exact scoped identity with `PlayerIdentityService.resolveIdentity`. That method does not open an identity session or emit `SESSION_STARTED`.
- Authenticated sessions are in-memory only. The API provides a current-session lookup, exact opaque token validation, explicit end, revocation, and automatic expiration. Tokens include a monotonically increasing generation and cannot be constructed by API consumers.
- Capacity, identity-resolution timeout (at most five minutes), and session lifetime (at most 24 hours) are bounded. Scheduling failure, identity-store failure, mismatch, disconnect, supersession, timeout, expiration, revocation, or shutdown fails closed. Runtime configuration has no default because the service is intentionally not wired.
- Authentication state grants no permissions and is not authorization. No auth listener, command, module registration, gameplay gate, or production Velocity plugin is added in this phase.

```text
CONNECTED_UNTRUSTED
  -> EVIDENCE_VERIFIED
  -> IDENTITY_RESOLVING
  -> AUTHENTICATED
  -> ACTIVE
  -> ENDED | REVOKED | EXPIRED

Any pre-active failure -> DENIED
```

The state machine rejects skipped transitions and all transitions out of terminal states. Reconnect supersedes prior work for the same platform player; late storage callbacks cannot activate a superseded generation. Future Bukkit/Folia side effects must be scheduled through `VaelithScheduler` to the owning entity and revalidate the token there.

## Persistence and migration V2

Phase 4B.1 adds **no authentication or credential tables and no persistent auth sessions**. It does add the scoped identity-evidence table needed to store canonical identity provider, authentication method, assurance source, and verification independently.

`V2__separate_identity_method_and_assurance.sql` is additive and preserves the V1 table:

- Creates `vaelith_player_identity_evidence` with the existing exact global scope key, scoped profile FK, canonical provider UUID key, method/source checks, verified flag, and timestamps.
- Copies existing `MOJANG` and `OFFLINE` mappings into the new table. Existing player IDs, external IDs, profiles, history, preferences, and timestamps are preserved.
- Existing V1 `MOJANG` rows map to `MOJANG_SESSION` / `NATIVE_SERVER`, as required by V1's original check. V1 `OFFLINE` rows map to `NONE` / `UNVERIFIED_OFFLINE`.
- Leaves every legacy `TRUSTED_PROXY` row in the original V1 table, unchanged and separately readable as `LEGACY_TRUSTED_PROXY`. It does not copy, promote, merge, delete, or remap those records.
- Keeps the original V1 table intact as a compatibility/legacy store. New identity writes use only `vaelith_player_identity_evidence`; legacy `TRUSTED_PROXY` is read-only.

When native and trusted-proxy evidence for a canonical Mojang identity is observed, both resolve by the same V2 provider/UUID key. The latest accepted metadata may update the mapping's method/source; authentication sessions retain the exact source for their own lifetime. Cross-server ordering still depends on host clocks, as documented for Phase 3.

## Security properties and explicit limits

- Velocity modern forwarding verifies forwarded-payload integrity and possession of the forwarding secret. It does **not** prove that the player completed official Mojang authentication: an offline-mode Velocity session can produce valid modern-forwarded data.
- Official premium assurance is a separate fact: the native platform must report its successful online-mode login, or a future trusted proxy adapter must verify a session-bound assertion derived from Velocity's per-connection `Player.isOnlineMode()==true`.
- The Phase 4B.1 `TRUSTED_VELOCITY` evidence factory is internal and reserved. No production code can call it from an installed companion because there is no companion/verifier in this phase.
- `AuthServiceImpl` does not permit an `OFFLINE` or legacy proxy identity to authenticate as premium, and it does not add local-password behavior.
- Session state is process-local, bounded, expires within a configured maximum of 24 hours, and is invalidated on lifecycle cleanup. Consumers must check `isCurrent(token)` immediately before any protected action. No API call authorizes an action by itself.
- `VerifiedLoginEvidence` is an internal Java trust boundary, not a sandbox against hostile code loaded in the same JVM. External plugins remain trusted in-process code.
- This implementation does not prove native Paper/Leaf/Folia login behavior, proxy assertion delivery/source binding, backend isolation, a Folia auth gameplay gate, or public-network security.

## Automated verification and acceptance

Phase 4B.1 acceptance required:

1. Unit tests for evidence binding, state transitions, bounds, generation fencing, stale callbacks, expiration, end/revocation, scheduler/storage failure, and shutdown cleanup.
2. SQLite and PostgreSQL migration tests that start from V1, seed `MOJANG`, `OFFLINE`, and `TRUSTED_PROXY` data, apply V2, verify preserved IDs/data with no legacy proxy promotion, repeat migration, and verify rollback/retry after a forced V2 failure.
3. Identity integration tests proving native and proxy assurance sources resolve the same canonical `MOJANG` player within an exact scope, while offline identity remains separate.
4. Java 21 bytecode compilation and full automated suite.
5. No gameplay activation: `AuthService` remains unregistered; no auth behavior is claimed on real Paper, Leaf, Folia, or Velocity runtimes.

Actual commands and outcomes are recorded in `docs/TESTING.md` and `docs/COMPATIBILITY.md`.

## Human approval and follow-up verification — 2026-11-30

The human approved Phase 4B.1 after confirming:

- File-backed SQLite 3.54.1.0 and disposable PostgreSQL 18.7 V1-to-V2 migrations preserve Vaelith player IDs, profiles, identity mappings, timestamps, username history, and preferences.
- Native `NATIVE_SERVER` and trusted `TRUSTED_VELOCITY` evidence for the same Mojang UUID resolve to one canonical `MOJANG` mapping and Vaelith Player ID within the same exact tenant/network scope on both supported databases.
- Existing `TRUSTED_PROXY` records remain byte-for-byte in the legacy table, are exposed as unverified legacy mappings, and are neither copied nor promoted.
- On both databases, a forced late V2 DDL failure rolls back the new evidence table and copied data; removing the injected conflict permits a successful retry, and subsequent migration runs are no-ops.
- `VerifiedLoginEvidence` and `IdentityEvidence` have no public constructors or public creation factories. This prevents construction through ordinary public service consumers; it is not a sandbox against hostile code in the same JVM.

The review also found and corrected an existing PostgreSQL test-isolation defect: the migration test appended `?currentSchema=...` even when the Testcontainers JDBC URL already contained query parameters. The helper now appends `&` when needed, and per-test schemas are verified independently.

The original clean test run had one `NativeLibraryNotFoundException` in `SqliteDataSourceHandleTest`. Its original stack trace/cause was not established. Subsequent isolated and full runs passed; this follow-up added 20 sequential isolated-driver open/use/close cycles and 12 concurrent cycles in the same test JVM, all successful. No repeatable SQLite dependency-isolation or resource-lifecycle defect was found; the original root cause remains unknown.

## Deferred work and stop boundary

- **Phase 4B.2 — proxy assertion feasibility gate:** approved on 2026-11-30 as feasibility only. Normal source/order/current-backend binding and backend switches passed on isolated Leaf and Folia; adversarial concurrent switching, reconnect/replay, and offline-forwarded-session rejection at the assertion boundary remain mandatory gates before production Velocity authentication approval. The isolated prototype is not production authentication.
- **Phase 4B.3 — standalone native premium integration:** separately authorized on 2026-11-30; see the current roadmap. It does not include production Velocity authentication.
- Later standalone native premium runtime integration, production Velocity companion, gameplay quarantine, and end-to-end hardening require separate phase authorization.
- Local passwords, credential storage, Argon2id, account recovery, hybrid login, web authentication, account linking/merging, and permissions are excluded from Phase 4B.1/4B.2. Hybrid remains a long-term product requirement; future research prioritizes Velocity and protected credential channels including HTTPS via Vaelith Web. HTTPS alone does not secure the Minecraft transport or prevent session interception.
