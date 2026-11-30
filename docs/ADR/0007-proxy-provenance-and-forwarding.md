# ADR-0007: Proxy provenance and modern-forwarding trust

- Status: Accepted with prototype gate by human approval on 2026-11-30
- Date: 2026-11-30
- Approval reference: Human Phase 4A approval on 2026-11-30. Phase 4B.2 was approved on 2026-11-30 as feasibility only; production proxy authentication remains separately gated.

## Context and evidence

Velocity modern forwarding uses a MAC-protected payload and is recommended over legacy forwarding for Minecraft 1.13+. Velocity's security guide still recommends firewalls and backend isolation. Modern forwarding preserves/forwards player information; it is not transport encryption and does not encode Vaelith local-password status. Velocity exposes `Player.isOnlineMode()` per proxy session, but the Bukkit backend runs offline-mode and cannot infer that per-player result from its own server setting. Velocity plugin-message documentation warns that a client can impersonate the proxy to a backend if plugin messages are forwarded without validation.

## Options considered

- Trust offline-mode UUID/IP data or the legacy BungeeCord forwarding fields.
- Trust all modern-forwarded sessions based solely on the backend's matching shared forwarding secret.
- Restrict the proxy trust domain to a fixed premium-only online-mode proxy with modern forwarding and a private backend, while providing a separate per-session assertion to establish authentication at the backend.
- Send an unsigned generic boolean on a plugin-message channel.

## Accepted direction

- Verified premium Minecraft identity remains canonical provider `MOJANG`; the assertion assurance source is `TRUSTED_VELOCITY`. `TRUSTED_PROXY` is legacy-only and never proof.
- Prefer Velocity modern forwarding only, with a strong secret, exact Paper proxy settings, loopback/private backend listener, and a network firewall. Do not accept legacy forwarding as a Vaelith trust source.
- Modern forwarding alone must never establish premium authentication. A backend must validate the separate, challenge-bound, versioned HMAC-SHA-256 assertion before creating `TRUSTED_VELOCITY` evidence.
- Use distinct forwarding and assertion credentials; assertion keys are backend-specific or equivalently isolated, and support rotation and revocation. Validate issuer, subject, audience, exact scope, expiry, connection generation, bounded challenge, strict format/size, single-use consumption, and MAC in constant time.
- The assertion design is approved as the implementation direction, but production use is blocked until a public plugin-message prototype proves current-connection binding. If it cannot, stop and propose an authenticated private control channel.
- Handle Vaelith control messages at Velocity and consume them rather than blindly forwarding client-originated plugin messages.

## Consequences and failure modes

- A valid modern-forwarding MAC proves control of the configured forwarding secret and payload integrity, not Mojang authentication or local-password success. An offline-mode proxy can issue valid modern-forwarding data.
- A leaked/mismatched secret, directly reachable backend, wrong online-mode config, legacy mode, malformed/expired/replayed assertion, or client-sourced message fails closed.
- Modern forwarding does not protect password confidentiality; offline-mode client transport requires a separate privacy/confidentiality design.
- The signed assertion must not become an authorization token; permissions remain a separate service and policy.

## Phase 4B.2 gate and implementation status

The human approved the challenge-bound assertion direction with the conditions above and authorized the Phase 4B.2 isolated feasibility prototype on 2026-11-30. Its evidence was approved on 2026-11-30 as feasibility only: normal source/order/current-backend binding and switching passed on Leaf and Folia. Phase 4B.1 defines only the restricted `TRUSTED_VELOCITY` evidence contract; it includes no Velocity companion or assertion encoder/verifier and cannot authenticate a proxy session. Adversarial concurrent switching, reconnect/replay, offline-forwarded-session rejection at the assertion boundary, private backend reachability, and remaining production runtime gates are still mandatory. Production Velocity authentication requires their completion and separate human approval.

## Validation / tests

Phase 4A used isolated copies only: Velocity 4.3.1 build 45, Leaf 1.21.11 build 185, and Folia 1.21.11 build 14, all with loopback listeners. With modern forwarding configured, an explicit-offline protocol fixture reached both Paper-derived backends. Direct connections to each backend were denied; a mismatched Leaf forwarding secret was denied. The fixture did not perform Mojang authentication and does not establish public-network security or encryption.

A temporary Velocity plugin also exercised the public `PreLoginEvent` per-connection mode selector: forced offline reached the isolated Leaf backend, while forced online denied a fake client lacking a premium session. A separate online-mode proxy probe recorded `Player.isOnlineMode()==true` for a coordinated authenticated client; Velocity connected to Leaf and the human confirmed reaching the isolated test world. This is one successful premium login/forwarding observation, not a backend-verified Vaelith assertion or a broad compatibility claim. No production backend configuration or Vaelith auth code was added. Test evidence and limitations are in `docs/PHASE_4A.md`.
