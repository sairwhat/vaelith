# Player identity and authentication

## Identity foundation

Phase 3 provides stable internal Vaelith player IDs, scoped provider UUID mappings, username history, preferences, offline lookup and an asynchronous identity-session lifecycle. Names never establish identity. Identity provider, authentication method and assurance source are distinct facts: verified premium accounts use canonical provider `MOJANG` whether native authentication is attested by `NATIVE_SERVER` or a verified Velocity assertion by `TRUSTED_VELOCITY`. Both routes resolve the same exact scoped Mojang UUID to the same Vaelith Player ID.

Offline observations remain `OFFLINE` / `NONE` / `UNVERIFIED_OFFLINE`. Legacy `TRUSTED_PROXY` mappings are read-only and never silently promoted or linked. Migration V2 copies existing canonical `MOJANG`/`OFFLINE` rows into `vaelith_player_identity_evidence` and leaves legacy V1 records unchanged.

## Authentication contracts

Phase 4B.1 defines restricted `VerifiedLoginEvidence`, typed `AuthService`, a fail-closed state machine, and ephemeral expiring generation-fenced session tokens. Authentication resolves identity without emitting `SESSION_STARTED`. Authentication does not grant authorization. The service is not registered, no login listener/gameplay quarantine is installed, and the implementation is not active in normal gameplay.

The secure default is premium-only: native successful online-mode authentication or a separately verified per-session Velocity assertion. Modern forwarding proves integrity of forwarded data, not that Mojang authentication succeeded; an offline-mode proxy can produce a valid modern-forwarding payload. Phase 4B.2 is authorized to prototype the public-message assertion transport in isolation; production Velocity support remains gated on a successful feasibility review and separate approval.

## Deferred hybrid requirement

Hybrid authentication remains a long-term Vaelith product requirement, but local passwords, credential storage, Argon2id, recovery and hybrid login are excluded from Phase 4B.1 and 4B.2. Future research prioritizes Velocity and protected credential channels including HTTPS through Vaelith Web. HTTPS alone neither encrypts the Minecraft client link nor prevents session interception. Standalone public vanilla-client hybrid remains unsupported unless a reviewed secure solution and complete pre-auth restrictions are proven. No username-based linking or automatic premium-to-offline downgrade is allowed.

See `docs/ADR/0005-player-identity-foundation.md` through `docs/ADR/0008-local-credential-storage.md`, `docs/PHASE_4B1.md`, and `docs/SECURITY.md`.
