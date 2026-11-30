# Technology stack

| Layer | Direction |
|---|---|
| Minecraft | Java 21 bytecode; Paper 1.21.11 API compilation baseline; Leaf 1.21.11 is the primary local development runtime; native Paper/Folia schedulers are implemented; use the server-appropriate JVM |
| Proxy | Velocity API; separate companion JAR |
| Build | Gradle Kotlin DSL, wrapper, version catalog, Shadow as needed |
| Scheduling | VaelithScheduler over native entity/region/global/async APIs; implemented without FoliaLib |
| Plugin libraries | Phase 2 approved HikariCP 7.1.0, Flyway Open Source 13.13.0, SQLite JDBC 3.54.1.0, and PostgreSQL JDBC 42.7.15; review `docs/ADR/0003-storage-runtime.md`. Other candidates remain unselected. |
| Backend | TypeScript, Fastify, Drizzle candidate, REST and WebSocket |
| Web | Next.js, Tailwind, shadcn/ui, React Flow for later visual workflows |
| Storage | SQLite, PostgreSQL; optional Redis |
| JS tooling | pnpm workspace, TypeScript strict mode, optional task runner |
| Tests | JUnit, Testcontainers, Vitest, Playwright; real Paper/Folia/Velocity tests |
| Deployment | Docker Compose, Caddy, GitHub Actions |

Phase 0 verified the toolchain baseline. Phase 2 approved and pinned only the storage dependencies required for its deliverable. Phase 4A has provisioned Velocity 4.3.1 for local feasibility only; its Java 25 minimum and any companion-plugin bytecode baseline remain proposed compatibility inputs, not a production dependency decision. Do not add libraries until needed. No NMS unless an approved, isolated compatibility adapter is unavoidable.
