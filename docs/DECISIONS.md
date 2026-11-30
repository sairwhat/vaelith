# Decision register

## Approved direction
- Name: Vaelith; white-label branding.
- Standalone, Connected, Network modes; same gameplay JAR where compatible.
- Global, Group, Local scopes; PostgreSQL central, SQLite standalone default, Redis optional, YAML bootstrap.
- Paper/Folia with Minecraft 1.21.11 minimum target, VaelithScheduler abstraction and native region-aware APIs as first choice.
- Leaf 1.21.11 is the primary local development runtime; Paper API 1.21.11 remains the compile baseline, with no Leaf-specific API dependency. Paper and Folia remain platform validation targets.
- Java 21 compilation target, Gradle Kotlin DSL, Fastify/TypeScript, Next.js, Tailwind/shadcn, pnpm monorepo, REST/WebSocket, Docker Compose/Caddy.
- Multi-tenancy by design; self-hosted first. Phase approval model.
- Unified permission groups with configurable categories; virtual multi-currency economy first, physical/hybrid later.
- Requested Auth: verified premium auto-login, optional hybrid password accounts; Velocity companion early. Never infer verification from username.
- Studio lives within Panel. Essentials, ranks, economy, kits and dynamic commands are primary features.

## Proposed details (review during relevant phases)
Permission conflict precedence, default scope rules, exact data schemas, reward mailbox recovery strategy, configuration overrides, visual editors, audit retention, external providers, commercial release tiers and individual module features. The documents describe intended direction, not promises of parity or confirmed support.

Phase 2 storage decisions were approved by the human on 2026-11-30: HikariCP/Flyway Open Source with SQLite and PostgreSQL JDBC; asynchronous bounded transactions; exact tenant/network/level scope keys and prepared predicates. See `docs/ADR/0003-storage-runtime.md`, `docs/ADR/0004-exact-storage-scope-keys.md`, and the approval record in `docs/PHASE_2.md`.

Phase 3 Player Identity was approved by the human on 2026-11-30; see `docs/PHASE_3.md`. ADR-0005 records proposed internal UUID, provider/provenance mapping, network-global isolation, username history, cache/session and lifecycle-event decisions. It remains **proposed** pending separate architectural review; Phase 3 approval does not accept its decisions. Phase 4A — Authentication Architecture and Feasibility — is complete and **awaiting human approval**; see `docs/PHASE_4A.md`. ADR-0006 through ADR-0008 are proposed and unaccepted. Production authentication, Phase 4B, account linking/merging, permissions and later phases remain unauthorized.

## Open / validation required
- Verify current Paper, Folia, Velocity APIs, Java runtime matrix, and dependency availability; pin exact versions in Phase 0. Newer Minecraft versions are test targets, not unconditional support.
- Standalone hybrid login and protected credential transport remain unproven in Phase 4A; see its scenario matrix. Velocity is the preferred network architecture candidate, not an approved implementation. No insecure fallback.
- Prove Bukkit permission interoperability, wildcard behavior and third-party attachment handling. Do not claim drop-in LuckPerms replacement before testing.
- Synchronous Vault compatibility vs. asynchronous remote economy; no blocking ticks or false success.
- Dynamic root command registration/removal, inventory reward crash consistency, scoped cross-store atomicity, safe live reload.
- Final identity collision/upgrade policy, name/domain/trademark clearance, commercial licensing and store/payment compliance.
- Determine precise tenancy model, schema design, retention and recovery objectives, deployment resource requirements.
