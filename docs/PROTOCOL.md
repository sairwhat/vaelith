# Communication protocol

REST for authenticated administrative queries and operations; outbound WebSocket for server pairing, events, configuration and acknowledgements. TLS required outside explicitly isolated development. Versioned language-neutral JSON Schema; validate on both Java and TS sides.

Proposed envelope fields: protocolVersion, type, messageId, correlationId (optional), revision (when applicable), scope {tenantId, networkId, kind, scopeId}, payload. Server identity and permitted scope derive from authenticated connection, not client-provided IDs. Define explicit errors, timestamps, size limits, timeouts, retryability, ordering and idempotency by operation.

Pairing: administrator creates short-lived one-use code; console exchanges it over TLS for server-specific revocable credentials. Never put secrets in URLs/logs. Rotate credentials, reject replay, revoke sessions and enforce scoped operations. Heartbeats indicate connection, not authority to mutate data.

Synchronization: backend persists desired revision; plugin validates supported schema/capabilities, applies complete snapshot or rejects, acknowledges revision and error. Reconnect negotiates protocol, compares last applied revision, requests resync if needed. Do not treat send as apply. Critical writes require durable authoritative acknowledgement; offline policy per module.

Phase 0 defines minimal contract and validation fixtures. Early vertical slice should prove pairing, config revision, ack, reconnect and unauthorized cross-tenant rejection before broad web implementation. Protocol examples are not final schemas.
