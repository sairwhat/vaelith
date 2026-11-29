# Developer API

Expose versioned public interfaces for services when implemented: player identity, authentication status, permissions and attributes, economy, commands, messaging, placeholders, actions, conditions, triggers, variables, menu data sources, rewards and statistics. Consumers declare dependency/capability requirements. External extensions use normal plugin lifecycle and explicit registration/unregistration. No custom JAR loader.

Contracts must specify thread ownership, asynchronous results, error types, scope, idempotency, authorization and lifecycle. Do not return mutable internal caches or database entities. Do not expose privileged mutation methods without a trusted caller boundary and auditing. External Java plugins run inside the same trusted process; API checks are not a sandbox.

Phase 1's internal core contract provides module dependencies/lifecycle, typed service registration, and `VaelithScheduler`. Entity, region, global, and async thread ownership and cancellation behavior are documented on the scheduler API and in `docs/PHASE_1.md`. These are currently in the plugin artifact's internal core package, not a separately versioned extension API; external module compatibility is not promised.

Phase 2 adds internal `StorageService`: callers receive asynchronous readiness and transaction completion, pass an explicit `StorageScope`, and run JDBC work only on bounded storage workers. Normal callback completion commits; failures roll back. Queue saturation and shutdown are explicit exceptional results. `StorageTransaction.scopePredicate()` binds the exact scope as prepared-statement parameters; it does not perform authorization and does not make trusted in-process JDBC callbacks a sandbox. Do not wait on a storage future from a tick thread or access Bukkit from a transaction callback.

Adapters: Bukkit permissions, Vault/VaultUnlocked, PlaceholderAPI, optional LuckPerms delegation/import, Velocity, future Floodgate. Verify APIs and licenses. One authoritative provider per domain/scope. Synchronous third-party interfaces may not safely support remote transactions; document limitations instead of blocking tick threads or faking success.
