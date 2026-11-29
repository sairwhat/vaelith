# Technology stack

| Layer | Direction |
|---|---|
| Minecraft | Java 21 bytecode; Paper 1.21.11 API compilation baseline; Leaf 1.21.11 is the primary local development runtime; Paper upstream compatibility and Folia remain validation targets; use the server-appropriate JVM |
| Proxy | Velocity API; separate companion JAR |
| Build | Gradle Kotlin DSL, wrapper, version catalog, Shadow as needed |
| Scheduling | VaelithScheduler over native entity/region/global/async APIs; FoliaLib optional if justified |
| Plugin libraries (candidates) | Adventure/MiniMessage, Configurate, JDBC, HikariCP, Flyway, Jackson, Caffeine, Argon2id implementation |
| Backend | TypeScript, Fastify, Drizzle candidate, REST and WebSocket |
| Web | Next.js, Tailwind, shadcn/ui, React Flow for later visual workflows |
| Storage | SQLite, PostgreSQL; optional Redis |
| JS tooling | pnpm workspace, TypeScript strict mode, optional task runner |
| Tests | JUnit, Testcontainers, Vitest, Playwright; real Paper/Folia/Velocity tests |
| Deployment | Docker Compose, Caddy, GitHub Actions |

Phase 0 must verify current official docs, licenses, availability and supported versions before pinning exact dependencies. Do not add libraries until needed. No NMS unless an approved, isolated compatibility adapter is unavoidable.
