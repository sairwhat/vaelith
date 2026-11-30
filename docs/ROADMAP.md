# Roadmap

Phase 0 was approved on 2026-11-29. Phases 1–3 were approved on 2026-11-30; compatibility gaps remain in `docs/COMPATIBILITY.md`. Phase 4A and ADR-0005 through ADR-0008 were approved by the human on 2026-11-30 with the recorded amendments and gates. Phase 4B.1 — Authentication Contracts — was approved on 2026-11-30 after migration, identity, evidence-boundary, and SQLite loader follow-up checks; its service remains unregistered and inactive in gameplay. Phase 4B.2 — Proxy Assertion Prototype — was approved on 2026-11-30 as feasibility only, not as production authentication. Adversarial concurrent-switch, reconnect/replay, offline-forwarded-session assertion rejection, and other production runtime checks remain mandatory before production Velocity authentication approval. Phase 4B.3 — Native Premium Authentication — is separately authorized and in progress on `feature/phase-4b3-native-premium-auth`. Hybrid authentication remains a long-term requirement but is not part of Phase 4B.

| Phase | Deliverable | Minimum acceptance |
|---|---|---|
| 00 | Repository, toolchain, architecture decisions | Reproducible build, Leaf/Folia minimal plugin smoke, verified version matrix and documented gaps — **approved 2026-11-29** |
| 01 | Module lifecycle, VaelithScheduler | Module/service lifecycle, bounded native scheduling, cancellation, validated config, automated tests and Leaf/Folia checks — **approved 2026-11-30; independent-region concurrency, real-server in-flight shutdown, and Paper runtime checks deferred (see compatibility matrix)** |
| 02 | Storage and scope management | SQLite default, PostgreSQL alternative, versioned migrations, bounded async transactions, validated Global/Group/Local scopes — **approved 2026-11-30** |
| 03 | Player identity | Immutable Vaelith player IDs, provider-scoped mappings, isolated profiles, asynchronous identity lifecycle — **approved 2026-11-30; ADR-0005 later accepted with amendment in Phase 4A** |
| 04A | Authentication architecture and feasibility | Threat model, state/trust contracts, platform/forwarding matrix, ADRs 0005–0008, isolated Velocity/API prototypes — **approved 2026-11-30** |
| 04B.1 | Authentication contracts | Canonical identity/provider-method-source split, restricted evidence, `AuthService`, state machine, expiring/revocable generation tokens, additive V2 migration, automated tests — **approved 2026-11-30; not wired to gameplay** |
| 04B.2 | Proxy assertion feasibility gate | Isolated public-plugin-message source/order/current-connection binding, HMAC challenge assertion, key separation/rotation/revocation, replay/tamper/expiry tests; private-control-channel fallback proposal if binding fails — **approved 2026-11-30 as feasibility prototype only; production Velocity authentication remains unapproved and gated** |
| 04B.3 | Standalone native premium integration | Native premium login gating on Paper/Leaf/Folia, no-fallback behavior and runtime validation — **authorized 2026-11-30; in progress; no Velocity production integration** |
| 04B.4 | Velocity production integration | Separately built companion and backend assertion verifier, private backend isolation, Java/runtime/license review — **planned; not authorized; depends on successful 04B.2 gate** |
| 04B.5 | Authentication hardening | End-to-end race/outage/restart/Folia testing, denial-before-gameplay proof and release acceptance — **planned; not authorized** |
| 05 | Ranks & Permissions | Deterministic resolver, expiry, inheritance and Bukkit integration tests |
| 06 | Economy | Exact balances, atomic transfers, ledger, concurrent/idempotent tests |
| 07 | Command engine | Policy validation, permissions, cooldowns, collision handling |
| 08 | Essentials | Homes/warps/teleport and core utilities with Folia tests |
| 09 | Actions, conditions, variables | Typed validation, execution limits, authorization and scoped state |
| 10 | Menus and placeholders | Secure inventory sessions, data sources and click/drag regression |
| 11 | Kits, rewards, mailbox | Eligibility, reservations, interrupted delivery recovery |
| 12 | Custom commands and automation | Validated definitions, safe execution and registration limitations |
| 13 | Chat and presentation | Scoped channels, signed-chat behavior and formatting tests |
| 14 | Backend and Connect | Secure pairing, revision publish/ack, tenant isolation |
| 15 | Panel | Role-scoped configuration forms and audit logs |
| 16 | Network synchronization | Multi-server scope, outage and reconnect tests |
| 17 | Moderation | Scoped punishments, cases, expiry and enforcement |
| 18 | Statistics and leaderboards | Aggregation, dedupe, scoped rankings and privacy |
| 19 | Studio visual editors | Draft validation, publish, preview, import review |
| 20 | Web | Public pages, profiles and account linking |
| 21 | Website builder | Safe components, branding, versioned publishing |
| 22 | Storefront | Compliance review, verified webhooks, entitlement/recovery |
| 23 | Migration tools | Dry-run and rollback for supported sources |
| 24 | Backup and recovery | Restore drill and integrity verification |
| 25 | Production hardening | Load, failure, security and platform matrix testing |
| 26 | Developer docs | API contracts and reproducible extension example |
| 27 | Distribution | License review, artifacts, installation/upgrade guide |

Initial release scope should be cut around stable core gameplay and optional connected management; full visual editors, advanced moderation, storefront, physical/hybrid currency, auctions, quests, community templates and hosted SaaS are expansions. Backup, security, protocol and critical risk tests start early; late phases deepen them. Do not claim support for untested platforms.
