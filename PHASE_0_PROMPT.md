# Phase 0 kickoff — paste into coding agent

You are the engineering agent for Vaelith. Read AGENTS.md and all planning documents under docs before making changes. Implement Phase 0 only. Do not build gameplay modules, Auth, database schemas, backend, dashboard or storefront yet.

1. Inspect repository, Git status, installed Java/JVMs, Gradle, Node/pnpm and OS. Do not overwrite existing work. Identify missing prerequisites.
2. Verify official documentation for Paper 1.21.11, available Folia builds, Velocity, Java compatibility and build tools. Pin verified compatible versions; record sources and dates. Do not assume newer releases are supported. Use Java 21 bytecode.
3. Establish minimal Gradle Kotlin DSL multi-project structure only as needed: a tiny Paper plugin distribution with stable Vaelith identity, clean enable/disable and a simple /vaelith version or status command if feasible. No future placeholder modules. Add wrapper, version catalog, .gitignore, reproducible build instructions and license/dependency notes. Do not set `folia-supported: true` as a claim without evidence; if used for smoke testing, explicitly label experimental compatibility.
4. Establish root pnpm workspace/build conventions without generating unnecessary web apps; define where shared schemas live. Create initial ADRs for approved architecture and unresolved risks. Draft a minimal versioned protocol envelope and validation fixtures only if useful for Phase 0; no networking service yet.
5. Plan early prototypes for hybrid authentication, permission interoperability, native scheduler ownership, network economy and dynamic commands. Provide test environment setup for real Paper/Folia/Velocity using separately provisioned lawful server builds. Do not commit binaries, EULA acceptance, passwords or runtime data.
6. Run build and available tests; if possible perform actual Paper/Folia smoke startup/shutdown. Record exact commands, version/build IDs, observed outcomes and limitations. If missing runtime or human EULA acceptance prevents tests, say so and supply manual steps; do not pretend they passed.
7. Update README, relevant docs and ROADMAP.md to awaiting approval. Report files changed, decisions, test results, blockers and Phase 1 prerequisites. Stop. Wait for explicit human approval before implementing Phase 1.

Ask before significant architectural deviations; if a choice is necessary and reversible, document it. No speculative scaffolding or implementation beyond Phase 0.
