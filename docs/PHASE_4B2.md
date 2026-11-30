# Phase 4B.2 — Proxy Assertion Feasibility

**Status:** **Approved by the human on 2026-11-30 as a feasibility prototype only.** This does not approve production proxy authentication.
**Branch:** `feature/phase-4b2-proxy-assertion-prototype`
**Stop boundary:** Phase 4B.3 native standalone authentication is separately authorized. Do not start Phase 4B.4 or wire this proxy prototype into production gameplay without separate approval.

## Scope and trust boundary

This phase tests whether public Velocity/Paper-derived plugin-message APIs can carry a session-bound assertion while preserving source and current-backend binding. The isolated prototype does not register Vaelith's `AuthService`, authorize gameplay, or change existing development server data. It adds no passwords, hybrid login, account linking, permissions, or production authentication.

The forwarding secret and each backend's assertion key are independently generated. Each configured backend has a distinct 32-byte HMAC-SHA-256 key, key ID, backend ID, tenant/network/scope binding, and bounded challenge store. Keys and runtime logs stay outside Git.

The version-1 binary protocol uses a fixed magic/version/type header and strict length, identifier, and trailing-byte checks. It carries a versioned challenge request, backend challenge, or HMAC assertion. Challenges and assertions bind subject, backend/audience, exact scope, connection ID, nonce, challenge ID and times. Assertions are single-use at the backend, use a constant-time MAC comparison, and have bounded expiry and clock skew. Backend key rings support bounded overlap, rotation, expiry and revocation; those key behaviors are covered by automated tests, not yet by runtime rotation.

The proxy unconditionally handles every message on the reserved channel before checking source or parsing data. It only considers a challenge when its source is a `ServerConnection`, its target is the expected `Player`, the session matches, and that exact server connection is still current. A request is sent through the current connection after `ServerConnectedEvent`; a delayed check re-reads and verifies the live connection to cover the event/current-server transition. A premium-only target denies pre-connect unless the proxy session reports online-mode authentication.

The backend observer does not gate gameplay. It creates bounded pending challenges and records verification only; unavailable or saturated observation skips verification without kicking a player. Its platform-specific entity task is confined to this prototype; any production integration must use `VaelithScheduler`.

## Automated verification

The standalone Gradle prototype pins the Velocity 4.3.1 API and the immutable timestamped Paper API artifact. Gradle canonicalizes Paper's unique timestamped snapshot to the mutable `-SNAPSHOT` base version in lock state, so the exact Paper coordinate is pinned directly in `build.gradle.kts` and excluded from the lockfile; the remaining configurations are dependency-locked.

Command:

```powershell
.\gradlew.bat -p phase4b2-prototype clean check proxyJar backendJar --no-daemon --max-workers=1
```

Latest result: **BUILD SUCCESSFUL; 14 tests, 0 failures, 0 errors, 0 skipped.** Coverage includes strict protocol parsing, HMAC tamper/context/expiry rejection, exact scope/session binding, backend-specific keys, key rotation/revocation, bounded single-use challenge concurrency, and strict properties. Proxy class-file major version is 69 (Java 25); backend class-file major version is 65 (Java 21).

## Runtime evidence to date

Runtime copies are isolated under `%LOCALAPPDATA%\Temp\opencode\phase4b2`. Only verified local server binaries and their runtime libraries/cache/version metadata were copied; no existing worlds, plugin data, configs, EULA acceptance, or databases were copied. All listeners bind to loopback. Started processes were stopped gracefully after each completed run.

| Runtime check | Result |
|---|---|
| Velocity 4.3.1 build 45, Leaf 1.21.11 build 185; Temurin 25.0.5+8 | Both scratch processes started successfully on loopback. The backend used modern forwarding, and the offline scratch proxy/backend modes were matched. |
| Offline client against a premium-only target | Velocity recorded `post-login=1`, `allowed=0`, `denied=1`; the unauthenticated session did not reach the backend. This is a simulated offline client, not a Mojang-authentication test. |
| Client-originated reserved-channel messages | The simulated client reached PLAY and sent deliberately invalid payloads in CONFIGURATION and PLAY. Velocity recorded client-source messages and `handled-at-tail` observations; the payloads were consumed. |
| Backend-originated challenge path | After the proxy requested a challenge for the established connection, Velocity recorded one backend-source message and handled it before forwarding. The offline proxy session was not eligible for an assertion; the backend accepted zero assertions, as expected. This verifies public-message source handling but does **not** verify positive authenticated assertion acceptance. |
| Direct unauthenticated offline client to online-mode Velocity | The client disconnected before CONFIGURATION. This confirms rejection of that synthetic client, not success for a premium account. |
| Folia 1.21.11 build 14 backend startup | Both separately isolated Folia backends started with the observer on loopback using Temurin 25.0.5+8. The two assertion keys matched their proxy profiles, differed from each other, and were distinct from the Velocity forwarding secret. |

The offline client-message runtime temporarily used a non-premium test profile so the fake client could reach PLAY; the profile was restored to premium-only afterward. That run did not enable authentication or gameplay gating.

### Coordinated Leaf online-mode client run

The human used an authenticated Java Edition 1.21.11 client on the isolated online-mode proxy at `127.0.0.1:25667`, then switched from `lobby` to `lobby-next` and back. The test exercised three established backend connections in one proxy session. It produced:

- Velocity: `post-login=1`, premium-target connects `allowed=3`, `denied=0`; established backend connections `3`; challenge requests sent `3`, failed `0`; backend-source reserved-channel messages `3`; client-source reserved-channel messages `0`; messages observed as handled at the event tail `3`.
- Leaf backend: challenges issued `2`, requests received `2`, assertions received and accepted `2`.
- Leaf-next backend: challenge issued `1`, request received `1`, assertion received and accepted `1`.
- Both backends and the proxy shut down gracefully; all three loopback listeners are closed. No observation capacity was skipped.

This is positive end-to-end evidence that Velocity's public API can request backend-specific challenges, identify backend-originated messages, bind each response to the current server connection, and validate assertions across a normal two-backend switch sequence on Leaf. It is one human-driven session, not a concurrent switch stress test or a broad reliability claim. The user did not provide credentials or launcher arguments; none were inspected.

### Coordinated Folia online-mode client run

The human repeated the authenticated Java Edition 1.21.11 test on the isolated Folia 1.21.11 build 14 backends at `127.0.0.1:25673`, switching between `folia` and `folia-next`. The synthetic offline-client probe was rejected before CONFIGURATION. The authenticated session produced:

- Velocity: `post-login=1`, premium-target connects `allowed=3`, `denied=0`; established backend connections `3`; challenge requests sent `3`, failed `0`; backend-source reserved-channel messages `3`; client-source reserved-channel messages `0`; messages observed as handled at the event tail `3`.
- Folia backend: challenges issued `2`, requests received `2`, assertions received and accepted `2`.
- Folia-next backend: challenge issued `1`, request received `1`, assertion received and accepted `1`.
- Both Folia backends and the proxy shut down gracefully; all three loopback listeners are closed. No observation capacity was skipped. Scratch plugin jars matched the built artifacts.

This confirms the same public-API source and current-backend binding path on Folia for a normal backend-switch sequence. As with Leaf, this was a single human-driven session, not a concurrent switch stress test. The user provided no credentials or launcher arguments; none were inspected.

## Mandatory gates before production Velocity authentication approval

- A dedicated adversarial concurrent-backend-switch race and reconnect/replay runtime test were not performed.
- An offline-mode forwarded session has not yet been driven through the assertion boundary to prove that it is rejected there. (The separate online-mode proxy gate rejected a synthetic offline client before CONFIGURATION.)
- Complete the other production network/runtime checks in `docs/PHASE_4A.md`, `docs/COMPATIBILITY.md`, and the future Phase 4B.5 hardening gate, including private backend reachability and denial before protected gameplay.
- Automated challenge-consumption concurrency and replay/tamper/expiry tests passed; runtime shutdown was graceful on both platforms. These results do not replace the outstanding runtime gates above.
- Normal backend switching produced a fresh accepted assertion on the expected backend for all three connections on both Leaf and Folia. Public API current-connection binding passed the feasibility test; a private control-channel fallback is not indicated by the observed results.

These are mandatory before any production Velocity authentication approval. They do not block the separately authorized standalone native authentication work in Phase 4B.3. The Phase 4B.2 artifact remains isolated and is not used by production authentication.

No Phase 4B.4 work may begin without separate human approval.
