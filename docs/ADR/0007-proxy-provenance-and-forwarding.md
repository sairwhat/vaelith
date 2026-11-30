# ADR-0007: Proxy provenance and modern-forwarding trust

- Status: Proposed; Phase 4A review required
- Date: 2026-11-30
- Approval reference: None; this ADR is not accepted and authorizes no production implementation.

## Context and evidence

Velocity modern forwarding uses a MAC-protected payload and is recommended over legacy forwarding for Minecraft 1.13+. Velocity's security guide still recommends firewalls and backend isolation. Modern forwarding preserves/forwards player information; it is not transport encryption and does not encode Vaelith local-password status. Velocity exposes `Player.isOnlineMode()` per proxy session, but the Bukkit backend runs offline-mode and cannot infer that per-player result from its own server setting. Velocity plugin-message documentation warns that a client can impersonate the proxy to a backend if plugin messages are forwarded without validation.

## Options considered

- Trust offline-mode UUID/IP data or the legacy BungeeCord forwarding fields.
- Trust all modern-forwarded sessions based solely on the backend's matching shared forwarding secret.
- Restrict the proxy trust domain to a fixed premium-only online-mode proxy with modern forwarding and a private backend, and separately design a per-session assertion if hybrid/per-connection auth is introduced.
- Send an unsigned generic boolean on a plugin-message channel.

## Proposed decision

- Treat `TRUSTED_PROXY` as a claim that requires a concrete verifier; the enum or schema value is not proof.
- Prefer Velocity modern forwarding only, with a strong secret, exact Paper proxy settings, loopback/private backend listener, and a network firewall. Do not accept legacy forwarding as a Vaelith trust source.
- For a premium-only trust domain, review whether fixed proxy configuration plus authenticated modern forwarding is sufficient, and prohibit per-connection offline mode in that domain.
- If a backend needs per-player assurance or local-password status, require a separate versioned, audience/network/backend-scoped assertion from the trusted proxy. It must bind subject, method, session nonce, issue/expiry, replay policy and key ID, and be cryptographically verified by the backend. The transport and key-management design remain unselected.
- Handle Vaelith control messages at Velocity and consume them rather than blindly forwarding client-originated plugin messages.

## Consequences and failure modes

- A valid forwarding MAC proves control of the configured proxy secret and payload integrity, not Mojang authentication or local-password success.
- A leaked/mismatched secret, directly reachable backend, wrong online-mode config, legacy mode, malformed/expired/replayed assertion, or client-sourced message fails closed.
- Modern forwarding does not protect password confidentiality; offline-mode client transport requires a separate privacy/confidentiality design.
- The signed assertion must not become an authorization token; permissions remain a separate service and policy.

## Validation / tests

Phase 4A used isolated copies only: Velocity 4.3.1 build 45, Leaf 1.21.11 build 185, and Folia 1.21.11 build 14, all with loopback listeners. With modern forwarding configured, an explicit-offline protocol fixture reached both Paper-derived backends. Direct connections to each backend were denied; a mismatched Leaf forwarding secret was denied. The fixture did not perform Mojang authentication and does not establish public-network security or encryption.

A temporary Velocity plugin also exercised the public `PreLoginEvent` per-connection mode selector: forced offline reached the isolated Leaf backend, while forced online denied a fake client lacking a premium session. A separate online-mode proxy probe recorded `Player.isOnlineMode()==true` for a coordinated authenticated client; Velocity connected to Leaf and the human confirmed reaching the isolated test world. This is one successful premium login/forwarding observation, not a backend-verified Vaelith assertion or a broad compatibility claim. No production backend configuration or Vaelith auth code was added. Test evidence and limitations are in `docs/PHASE_4A.md`.
