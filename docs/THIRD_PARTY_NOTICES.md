# Third-party notices

Runtime dependencies bundled into the Vaelith plugin JAR for Phase 2:

| Component | Version | License | Purpose |
|---|---:|---|---|
| HikariCP | 7.1.0 | Apache-2.0 | Bounded JDBC connection pools |
| Flyway Core and PostgreSQL adapter | 13.13.0 | Apache-2.0 | Versioned migrations; Open Source artifacts |
| Xerial SQLite JDBC (includes SQLite native libraries) | 3.54.1.0 | Apache-2.0; see upstream `LICENSE` and `LICENSE.zentus` | Standalone SQLite provider |
| PostgreSQL JDBC | 42.7.15 | BSD-2-Clause | PostgreSQL provider |
| SLF4J API | 2.0.17 | MIT | Hikari logging API |
| Checker Qual | 3.55.1 | MIT | PostgreSQL JDBC annotations |

Build/test-only dependencies (not included in the plugin JAR): Shadow 9.6.1 (Apache-2.0), Testcontainers 2.0.5 (MIT), JUnit 5.13.4 (EPL-2.0), and their test/build transitive dependencies.

Upstream license and artifact references:

- [HikariCP 7.1.0](https://central.sonatype.com/artifact/com.zaxxer/HikariCP/7.1.0)
- [Flyway 13.13.0 source and Apache-2.0 license](https://github.com/flyway/flyway)
- [Xerial SQLite JDBC 3.54.1.0](https://github.com/xerial/sqlite-jdbc/releases/tag/3.54.1.0)
- [pgJDBC 42.7.15](https://jdbc.postgresql.org/changelogs/2026-11-23-42.7.15-release/)
- [Testcontainers 2.0.5](https://github.com/testcontainers/testcontainers-java/releases/tag/2.0.5)
- [Shadow 9.6.1](https://plugins.gradle.org/plugin/com.gradleup.shadow/9.6.1)
- [SLF4J 2.0.17](https://www.slf4j.org/license.html)
- [Checker Qual 3.55.1](https://central.sonatype.com/artifact/org.checkerframework/checker-qual/3.55.1)

The plugin artifact ships this notice at `META-INF/VAELITH-THIRD-PARTY-NOTICES.md`. Shadow keeps one copy when dependencies use the same `META-INF/LICENSE.txt` path; this summary identifies the direct runtime components and links their license sources, but is not a complete license inventory of every transitive dependency. Review and bundle the full license inventory before public distribution.
