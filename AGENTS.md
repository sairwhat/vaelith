# Agent instructions

## Working agreement
- Read this file and relevant documents before changing code. The human controls phase approval. Do not silently promote a proposal to an approved decision.
- Work on one authorized phase. Inspect existing files and preserve unrelated work. Report conflicts or missing prerequisites; make reversible local choices only when documented.
- Git operations are authorized for phase work: inspect branches/remotes, create and switch to `develop` and descriptive feature branches, stage, commit, and push to `origin`. Never merge into `main` without explicit human approval; never force-push or overwrite unrelated work.
- Prefer simple working code and public platform APIs. No speculative frameworks, empty future modules, silent fallbacks or unnecessary dependencies.
- Use Java 21-compatible bytecode for the Minecraft baseline; use Gradle Kotlin DSL and pinned dependencies/wrappers. The TypeScript workspace uses pnpm. Verify actual version and API compatibility before pinning.
- Folia safety is mandatory: entity/region/global/async ownership through VaelithScheduler, no blocking tick threads, no unsafe cross-region reads or writes, bounded queues and cancellation on shutdown. Read FOLIA.md.
- Never trust usernames, client inputs, forwarded identities without verification, cached privileges beyond policy, or untrusted configuration. Never log credentials. Do not weaken authentication to make tests pass.
- Use authoritative domain services, scoped IDs, exact money arithmetic, transactional persistence, idempotency and explicit failure states. Do not write shared data in disconnected replicas.
- Migrations are versioned and tested; avoid destructive schema changes. Preserve data and document recovery. Validate every externally supplied schema.
- Use tests that assert behavior, including invalid inputs, concurrency and restart scenarios. Mock tests cannot establish real Paper/Folia compatibility. Record actual platforms and versions exercised.
- Keep APIs and protocol contracts backward-compatible or explicitly versioned. Separate public API from internals. Document breaking changes and licensing obligations.
- Do not download or redistribute Minecraft server binaries as part of repository commits. Use lawful test setup; human accepts EULA where required. Do not invent test results.

## End of phase
Report files changed, behavior, decisions made, commands executed, results, manual tests, limitations and next phase dependencies. Update ROADMAP.md to `awaiting approval`, not `approved`. Stop after the authorized phase. If blocked, record evidence and safe alternatives.
