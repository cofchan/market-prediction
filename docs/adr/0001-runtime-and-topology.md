# ADR 0001 — Java 21 modular monolith

Accepted for Phase 1. The explicit delivery request selects Java 21 over the Java 25 default in AGENTS.md. Maven targets release 21 and CI and the runtime image use Java 21. Spring Boot MVC owns the API and JDBC access. Flyway versions PostgreSQL schema. Vue uses the Java HTTP contract via a same-origin reverse proxy. Compose keeps the database on its internal network and binds the web ports to localhost.

Python 3.12 is a separate offline environment. The Java runtime builds from a JRE base with only the packaged application. The initial service needs no scheduler, cache or separate training service. Adding those components requires an operational use case.

Spring Boot 3.5.16 is the final public release of the required 3.x line. The initial 3.5 build pinned newer Tomcat 10.1, Jackson 2.21 and PostgreSQL JDBC patches where the Boot BOM lagged security fixes. A supported spring-webmvc patch for Spring Boot 3.x requires access to Spring Enterprise. Changing the major Boot version or using a paid dependency source requires approval. See the [Spring Boot 3.5.16 release announcement](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/) and [Spring Framework 6.2.20 release notes](https://enterprise.spring.io/projects/spring-framework/6.2.20/).

## Approved Spring Boot 4.1 upgrade

The user approved Spring Boot 4.x to remediate CVE-2026-47884 and CVE-2026-47890. Boot 4.1 replaces Boot 3.5 and uses the Spring Framework 7 line with public security fixes. The backend uses the Boot 4 Web MVC and Flyway starters, Boot 4 test integration, and Springdoc 3. Java 21 remains the Phase 1 build and runtime target. The application retains its Compose topology and existing Flyway migrations. See the [Spring Boot 4 migration guide](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide).
