# Architecture

## Repository layout (target, create only as needed)
```
minecraft/             # Gradle multi-project: api, core, platform-paper, distribution
  modules/             # Domain modules
  integrations/        # External providers
  proxy-velocity/      # Separate proxy artifact
apps/backend/          # Fastify
apps/dashboard/        # Next.js Panel
apps/website/          # Next.js Web
packages/protocol/     # Language-neutral JSON schemas
packages/sdk/          # TS API client
packages/ui/           # Shared web components
infrastructure/        # Compose, Caddy, deployment scripts
development/           # Local test setup (no committed server binaries)
docs/
```

## Runtime
One modular Minecraft JAR with explicit dependencies, feature toggles, initialization and reverse-order shutdown. Fail closed if a required module fails. Optional modules must expose capabilities; consumers validate availability. Shared services are injected via explicit interfaces; domain modules never update another module's tables directly. Public API is separate from platform internals. Extensions use normal plugin lifecycle, no custom JAR loader.

Phase 1 implements required-module registration, dependency preflight/topological startup, reverse-order rollback/shutdown and lifecycle-scoped typed service registrations in `core/`. Phase 2 adds a required storage module and typed `StorageService`; provider opening and migrations run asynchronously so synchronous module lifecycle callbacks do not wait for I/O. Phase 3 adds the storage-dependent player-identity module; database work remains asynchronous and Bukkit callbacks return through the owning entity scheduler. Approved Phase 4B.1 adds internal authentication contracts and ephemeral session fencing, but deliberately does not register the service or activate gameplay restrictions. Phase 4B.2's isolated proxy-assertion feasibility prototype is approved as feasibility only; it remains disconnected from production authentication. Phase 4B.3 separately authorizes standalone native premium authentication.

Standalone: local gameplay and configuration authority, SQLite default or PostgreSQL. Connected: one plugin paired to a backend, local gameplay remains available; backend manages desired published configuration and synchronized read models. Network: scoped shared state owned by central services, local state remains local. The plugin initiates outbound TLS connections; no public plugin HTTP listener required. Each proxy/server has separate scoped credentials.

Tenant → network → server and group. Every shared resource has tenant/network boundary and explicit scope (GLOBAL, GROUP, LOCAL). Group membership changes are versioned; overlapping memberships require deterministic applicability and explicit resource selection. Never conflate scope of a definition with scope of its runtime state (e.g., kit vs cooldown).

Configuration: draft → validate → review → publish revision → apply atomically per server → acknowledge. Lower scopes may override allowed fields only; no override of protected security controls. Rollback configuration is not rollback of player transactions. Standalone file changes and connected revisions have distinct authority. In-game changes in connected mode use same authorized backend service.

## Core services
Scheduler and module lifecycle are implemented in Phase 1. Phase 2 provides SQLite/PostgreSQL JDBC, migrations, bounded asynchronous transactions, and exact Global/Group/Local scope keys. Phase 3 adds scoped player profiles and session identity. Approved Phase 4B.1 defines but does not activate `AuthService`; Phase 4B.2's isolated proxy assertion feasibility prototype is approved as feasibility only and remains disconnected from production authentication. Phase 4B.3 implements standalone native premium authentication under separate authorization. Production proxy integration, local credentials, linking/merging, permissions, economy, commands, messages/localization, placeholders, actions/conditions/variables, menus, rewards, audit, and network remain gated by their approved phases. Use immutable snapshots for read-heavy state and bounded asynchronous execution.

## Authority and outages
Local state stays available if backend fails. Shared balance writes, kit reservations and permission mutations fail safely when authority unavailable. Cached permissions use bounded validity; privileged stale access is denied. Stats queue with bounded durable outbox, dedupe and explicit lag. Dashboard shows actual acknowledgements and stale/disconnected state. No split-brain reconciliation by last-write-wins for money or credentials.
