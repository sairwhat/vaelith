# Roadmap

Phase 0 was approved on 2026-11-29. Phase 1 was approved on 2026-11-30 with three compatibility checks explicitly deferred in `docs/COMPATIBILITY.md`. Phase 2 — Storage & Scope Management — was explicitly approved by the human on 2026-11-30 after Compose-backed PostgreSQL runtime verification; its approval does not close any deferred compatibility gate or distribution-license requirement. Phase 3 — Player Identity — was explicitly approved by the human on 2026-11-30; see `docs/PHASE_3.md`. ADR-0005 remains proposed and was not accepted by Phase 3 approval. Phase 4A — Authentication Architecture and Feasibility — is separately authorized and **awaiting human approval**; production authentication, Phase 4B, and later phases remain unauthorized. A premium-only Phase 4B scope is proposed in `docs/PHASE_4A.md` but is not approved. Scope and acceptance must be reviewed before each phase. Early risk prototypes and protocol fixtures are not deferred until the full module release.

| Phase | Deliverable | Minimum acceptance |
|---|---|---|
| 00 | Repository, toolchain, architecture decisions | Reproducible build, Leaf/Folia minimal plugin smoke, verified version matrix and documented gaps — **approved 2026-11-29** |
| 01 | Module lifecycle, VaelithScheduler | Module/service lifecycle, bounded native scheduling, cancellation, validated config, automated tests and Leaf/Folia checks — **approved 2026-11-30; independent-region concurrency, real-server in-flight shutdown, and Paper runtime checks deferred (see compatibility matrix)** |
| 02 | Storage and scope management | SQLite default, PostgreSQL alternative, versioned migrations, bounded async transactions, validated Global/Group/Local scopes — **approved 2026-11-30** |
| 03 | Player identity | Immutable Vaelith player IDs, verified-provenance identity mappings, isolated persistent profiles, asynchronous session lifecycle — **approved 2026-11-30; ADR-0005 remains proposed** |
| 04A | Authentication architecture and feasibility | Threat model, state/trust contracts, platform/forwarding matrix, proposed ADRs, isolated Velocity/API prototypes — **awaiting human approval; not approved** |
| 04B | Authentication implementation (proposal: premium-only; hybrid/local credentials excluded) | Native premium auth, reviewed proxy-session provenance, fail-closed behavior, runtime tests, and only necessary additive identity changes — **planned; not authorized; proposal requires separate approval** |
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
