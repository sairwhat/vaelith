# Developer API

Expose versioned public interfaces for services when implemented: player identity, authentication status, permissions and attributes, economy, commands, messaging, placeholders, actions, conditions, triggers, variables, menu data sources, rewards and statistics. Consumers declare dependency/capability requirements. External extensions use normal plugin lifecycle and explicit registration/unregistration. No custom JAR loader.

Contracts must specify thread ownership, asynchronous results, error types, scope, idempotency, authorization and lifecycle. Do not return mutable internal caches or database entities. Do not expose privileged mutation methods without a trusted caller boundary and auditing. External Java plugins run inside the same trusted process; API checks are not a sandbox.

Adapters: Bukkit permissions, Vault/VaultUnlocked, PlaceholderAPI, optional LuckPerms delegation/import, Velocity, future Floodgate. Verify APIs and licenses. One authoritative provider per domain/scope. Synchronous third-party interfaces may not safely support remote transactions; document limitations instead of blocking tick threads or faking success.
