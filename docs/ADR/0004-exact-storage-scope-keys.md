# ADR-0004: Exact Global, Group, and Local storage keys

- Status: Proposed; implemented provisionally in the Phase 2 branch, pending human phase approval
- Date: 2026-11-30

## Context

Storage needs a stable way to separate resources across Global, Group, and Local scopes without inventing future gameplay schemas or silently applying lower-scope fallback.

## Decision

- Represent a scope with an explicit level and non-empty stable `tenantId`, `networkId`, and `scopeId`.
- Global scopes use the canonical scope ID `global`; Group and Local scopes use their stable group or server ID. The level remains a separate key component, so equal text IDs at different levels do not collide.
- Bind the four standard columns (`scope_type`, `tenant_id`, `network_id`, `scope_id`) as JDBC parameters through `ScopePredicate`. It matches one exact scope and never performs fallback.
- Require every scoped repository query to use its transaction-bound predicate. Storage callbacks are trusted in-process code; the JDBC connection is not a sandbox and the predicate does not authorize a caller.
- Leave tenant ownership, network membership, group membership, actor authorization, and scope applicability to their authoritative future domain services. Do not persist group membership or gameplay records in Phase 2.

## Consequences

- SQLite and PostgreSQL tests use a test-only table to prove exact isolation across level, tenant, network, and scope ID. No speculative production domain schema is packaged.
- A later domain phase must decide which data can use each scope, perform authorization before selecting a scope, add scoped keys/constraints to its own migrations, and test repository queries against cross-scope access.
- Scope identifiers are opaque, case-sensitive ASCII stable IDs; they are not Minecraft usernames or client-supplied identity proofs.
