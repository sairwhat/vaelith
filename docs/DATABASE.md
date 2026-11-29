# Persistence and consistency

Use SQLite locally (serialized writes as appropriate, transactions, foreign keys) and PostgreSQL centrally. Redis is optional cache/messaging only, never sole authoritative storage for wallets or credentials. YAML is bootstrap/config, not player database. Select SQL implementation and migrations after testing both providers.

Every persistent resource uses stable identifiers, tenant/network/scope ownership where applicable, timestamps and schema version. Unique constraints must include intended scope. Schema migrations are ordered, repeatable where applicable, tested on existing data and backed up before destructive operations. Unknown future versions fail safely.

Economy: fixed-precision integer minor units or exact decimals with explicit precision and bounds; no float arithmetic. Atomic debit/credit with nonnegative constraints, transaction IDs, ledger entries and idempotency keys. Distinguish rejection from unknown outcome; retry with same key. No distributed atomicity claims across independent databases. Cross-store reward/purchase flows require durable entitlement and recovery state.

Network: central services own shared writes. Cached read models include revision, expiration and source. Outbox/inbox with deduplication, bounded retention and explicit ordering per aggregate. Do not replay obsolete credential or privilege changes. Statistics aggregate and checkpoint with explicit loss/lag policies.

Backups: consistent database backups, encrypted secret handling, restore drills, documented RPO/RTO (not yet chosen). Standalone-to-network migration requires identity mapping, dry run, maintenance or explicit cutover fence, integrity checks and rollback plan. Never merge accounts by matching name alone.
