# ADR-0008: Local credential storage and password verification

- Status: Accepted for Phase 4B scope by human approval on 2026-11-30
- Date: 2026-11-30
- Approval reference: Human Phase 4A approval on 2026-11-30. This accepts the Phase 4B exclusion and preserves hybrid as a long-term requirement; it does not authorize credential implementation.

## Context and evidence

The project security direction calls for Argon2id, per-password salts, rate limits, and bounded asynchronous hashing. OWASP currently lists 19 MiB memory, two iterations, and parallelism one as its minimum Argon2id configuration. RFC 9106 describes Argon2id and recommends benchmarking memory/time settings; for memory-constrained environments it gives a 64 MiB, three-iteration, four-lane recommendation. Vaelith supports standalone SQLite and PostgreSQL and uses additive, scoped migrations.

## Options considered

- Store plaintext/reversible passwords or use fast general-purpose hashes.
- Store credential verifiers in identity profile/preferences or key accounts by Minecraft username.
- Add a separate scoped auth-principal/credential model with self-describing verifier records and bounded verification.
- Select a Java Argon2 library and production parameters during feasibility work without target-runtime benchmarks or a license inventory.

## Accepted decision

- Never persist plaintext or reversibly encrypted passwords. Prefer Argon2id with unique random salts and an encoded PHC verifier, subject to selecting a reviewed implementation and target-specific benchmark.
- Treat the OWASP 19 MiB / 2 / 1 configuration as a candidate floor, not a production selection. Benchmark memory/time, concurrency, and abuse impact on supported Paper/Folia and proxy hosts. Respect RFC test vectors.
- Keep auth principals/handles and credentials separate from provider UUID mappings and preferences. A local handle is a lookup identifier, not identity proof; do not use Minecraft names to resolve Vaelith identity.
- Scope principals, credentials, uniqueness and foreign keys by the exact tenant/network. Additive SQLite/PostgreSQL migrations and restart/concurrency/revocation tests are required.
- Rate-limit before expensive hashing, use a dedicated bounded async work path, cap password input and queued memory use, compare verifiers safely, redact command/chat/log/telemetry data, and fail closed on queue saturation or store errors.
- Phase 4B excludes local password authentication, credential storage, Argon2id, recovery, and hybrid login. No credential table or dependency is introduced.
- Hybrid remains a long-term Vaelith product requirement. Future research prioritizes Velocity-based network architecture and protected credential channels, including HTTPS authentication through Vaelith Web.
- HTTPS/web authentication does not make the Minecraft client-to-proxy/backend link confidential and does not prevent session interception. Standalone public vanilla-client hybrid remains unsupported unless a reviewed secure solution is established.
- No Argon2 dependency, parameters, credential schema, rate-limit persistence, retention policy, pepper, or login UX is selected. These require a later separately authorized phase.

## Consequences and failure modes

- Memory-hard verification requires bounded concurrency; an unbounded queue or hashing on a tick/region thread creates denial-of-service and server-lag risk.
- Offline-mode Minecraft chat does not ensure password confidentiality, even with Argon2id at rest, HTTPS used for a separate web login, or modern proxy forwarding.
- Username-as-handle can cause squatting, collision, rename, and premium downgrade risks; explicit account-handle and proof-based linking rules are needed.
- Credential revocation and cross-proxy rate limits need authoritative transactional semantics; Redis cannot be the sole credential/revocation authority.
- Full dependency/transitive-license and vulnerability review remains mandatory before bundling.

## Validation / tests

Phase 4A reviewed OWASP/RFC guidance only. Phase 4B.1 still creates no password library, verifier, credential table, hash benchmark, migration, local account, or password. Future gates are tracked in `docs/PHASE_4B1.md` and remain outside the authorized scope.

## Implementation trade-offs (not a selection)

- The JDK does not provide a standard Argon2 API, so a future local-password feature needs a pinned implementation with a reviewed license and a bounded execution strategy.
- `org.bouncycastle:bcprov-jdk18on:1.87` is a researched Java implementation candidate. Its publisher describes the Bouncy Castle license as reading like MIT, but the exact license text is its own; review the artifact's license and every transitive/distributed component rather than relabeling it as MIT. The provider offers a Java implementation without requiring an OS-specific native binary, which is attractive for a Java 21 Paper/Folia plugin. It still adds a sizeable cryptographic dependency and must be version-pinned, vulnerability-reviewed, tested against RFC 9106 vectors, and checked for Java 21 compatibility before selection.
- If evaluated, use the library's Argon2id implementation directly and compare the derived verifier with a constant-time comparison. Benchmark candidate memory/time settings on the actual Leaf/Paper/Folia hosts; measure maximum concurrent memory and overload behavior, not just single-hash latency. The OWASP minimum and RFC 9106 memory-constrained recommendation remain reference points, not selected Vaelith parameters.
- A premium-only Phase 4B would need no local password table or Argon2 dependency. If hybrid credentials are separately requested, first approve a protected client credential channel, then decide whether this candidate or another implementation is preferable and define PHC/parser bounds, rate limits, bounded workers, schema, revocation, and migrations. No library or credential design is approved by this ADR.

References: [Bouncy Castle Java downloads](https://www.bouncycastle.org/download/bouncy-castle-java/), [Bouncy Castle license](https://www.bouncycastle.org/licence.html), [OWASP Password Storage Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html), and [RFC 9106](https://www.rfc-editor.org/rfc/rfc9106.html).
