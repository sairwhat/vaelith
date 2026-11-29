# Acceptance and testing

Each phase defines concrete acceptance tests before implementation. Unit tests for domain rules; integration tests for real storage, migrations and network protocol; real server tests for Paper/Folia/Velocity behavior; web end-to-end tests for authorization and publishing. Pin tested version matrix, include exact commands and outcomes. Never label mocks or compilation alone as platform validation.

Minimum recurring regressions: startup/shutdown, disabled modules, invalid config, permissions/tenant boundary, concurrent economy transfers, idempotent claims, duplicate events, backend outage and reconnect, crash/restore, stale permissions, thread ownership, malicious inputs and secret redaction. Use fixtures, disposable DBs and bounded test servers; no production secrets or data.

Phase status: planned → in progress → awaiting approval → approved. Blocked phases list evidence and alternatives. Human acceptance needed for major phases. CI runs feasible automated tests; actual Minecraft smoke tests may require manually provisioned runtime and EULA acceptance.
