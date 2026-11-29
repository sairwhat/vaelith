# Security model

Separate Minecraft player authentication, web staff/player sessions, server/proxy credentials and domain authorization. Never grant dashboard admin based solely on Minecraft rank. Deny by default for privileged operations. Verify authorization and tenant/network/resource scope at every API, WebSocket handler and service boundary. Test cross-tenant access, including background jobs and public read models.

Minecraft: official session verification for premium accounts; local passwords hashed with Argon2id, unique salts, rate limits and bounded async hashing. Premium-required identity cannot fall back to offline after failed verification. Use stable internal IDs and verified identity links. Proxy forwarding authenticated with supported mechanism and network firewall; no direct backend bypass. Pre-auth players cannot interact or receive privileges; external provider must explicitly signal verified sessions. No secrets in chat logs, command telemetry or audit records. Offline transport may not protect password commands from network interception; document this and consider protected login flow.

Web: secure cookies, CSRF defenses where relevant, session rotation/revocation, staff MFA target, password recovery safeguards, scoped roles and API credentials. Validate untrusted text/HTML/MiniMessage, escape placeholder data, rate-limit endpoints. Public API exposes allowlisted fields only; never expose IPs, private messages, hidden ranks or credentials.

Studio: predefined typed actions; no arbitrary scripts by default. Authorize publishing and execution separately; explicit elevated capabilities, safe parameter binding, allowlisted privileged commands, no unsanitized player substitution. Limit recursion, depth, execution time, event loops, fan-out and external requests. Imported templates require review. Disable arbitrary webhooks or constrain destinations to avoid SSRF.

Audit: actor, scope, target, outcome, redacted before/after, timestamp, correlation ID. Protect logs from unauthorized edits; retention configurable subject to law. Sensitive changes require confirmation/reauthentication as appropriate. No blanket claim of tamper-proof logs. Security review and abuse tests before public deployment.

Core runtime configuration is type/range validated and plugin startup fails closed on invalid scheduler limits. Asynchronous scheduler work is bounded by configuration; async callbacks must not access Bukkit state. Scheduler/module errors are logged with component context, and credentials must not be included in callback messages or exception text.
