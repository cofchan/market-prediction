# Implementation status

## Phase 1 foundation

**Phase 1 local acceptance passed.** The approved Spring Boot 4.1.3 upgrade passed functional verification and the blocking image scan. Hosted GitHub Actions has yet to run.

Implemented a Java 21 Spring Boot service with Spring MVC, JDBC, Flyway, Actuator and Springdoc. PostgreSQL now has the research schema and the S&P 500 and Nasdaq 100 catalog. Vue serves five research views with index and horizon controls and availability states. Python 3.12 provides offline metadata and digest validation for versioned model bundles. The ONNX Runtime Java and XGBoost4J profiles share a Java inference interface. The local Compose stack packages the Java application and Vue dashboard separately and runs each service as an unprivileged user.

Java 21 follows the explicit delivery request. The inference v1 contract represents a binary positive-return probability. Later profiles require explicit output and transformation semantics.

## Verification on 5 December 2026

| Command or check | Observed outcome |
| --- | --- |
| `cd backend-java && ./mvnw -B -ntp clean verify` on Temurin 21 | Three unit/MVC tests and two PostgreSQL 17.12 Testcontainers tests passed on Spring Boot 4.1.3. Both Flyway migrations applied. Spotless and SpotBugs passed. |
| `uv sync --locked`, `uv run --locked ruff format --check`, `ruff check`, `mypy`, `pytest` and `stock-training validate-bundle --help` in `training-python` | Formatting, lint and typing passed. Three synthetic contract cases passed, including class-order rejection and artifact tampering. CLI help executed. |
| `npm ci`, `npm run api:generate`, `npm run lint`, `npm run typecheck`, `npm test`, `npm run build`, `npm run test:e2e` and `npm audit --audit-level=high` in a clean frontend directory | Generated types matched. Lint, types and build passed. Two Vitest and two Chromium tests passed. npm reported zero vulnerabilities. Chromium ran in the Playwright Ubuntu 24.04 image because the host browser installer rejected Ubuntu 26.04. |
| `docker compose up --build --wait --wait-timeout 180` and `node scripts/compose-smoke.mjs` | Passed on a clean stack before and after a database restart. During the outage, `node scripts/compose-smoke.mjs --database-down` verified HTTP 200 for liveness and 503 for readiness and the catalog. The startup checks also verified non-root users and Temurin 21.0.13.1 without Python in the backend image. |
| Trivy 0.69.3 dependency and image scans at HIGH/CRITICAL | The dependency scan and rebuilt backend image scan exited 0. Trivy reported zero HIGH/CRITICAL findings in both the backend OS packages and the packaged Java archive. The previous Phase 1 PostgreSQL and frontend image scans also passed. |
| `actionlint .github/workflows/ci.yml` | Passed locally. Hosted GitHub Actions has yet to run. |

## Spring Boot security upgrade

The application now uses Spring Boot 4.1.3, Spring Framework 7.0.11 and Springdoc 3.2.1 on Java 21. Boot 4's Web MVC and Flyway starters and the new test modules replace the Boot 3 dependencies. The previous findings affected spring-webmvc 6.2.19. The updated Java image cleared both findings at the existing threshold without suppressions. The [XSLT advisory](https://spring.io/security/cve-2026-47884/) and [SSE advisory](https://spring.io/security/cve-2026-47890/) list 7.0.9 as the first public fixed release.

`docker compose build backend` and `docker compose up -d --no-build --wait` succeeded against the existing local stack. Flyway validated both stored migrations and reported that the schema was up to date. `node scripts/compose-smoke.mjs` passed for the live OpenAPI contract, routing, readiness and catalog. The backend runs as UID 10001 with Temurin 21.0.13.1 and no Python executables.

## Phase 2 started

The first slice imports daily closes from an operator-supplied CSV using Java. It writes observation and availability times and keeps corrections as distinct revisions. It serves source-specific history at `GET /api/v1/markets/{symbol}/history`, with optional availability cutoff and observation limit. It reuses the existing schema.

`./mvnw -B -ntp spotless:apply clean verify` passed on Java 21 with three unit/MVC tests and three PostgreSQL 17.12 integration tests. The synthetic history test verified duplicate replay, atomic rollback on conflicting revisions, cutoff selection, source isolation and limit validation. The documented Docker import command inserted three synthetic fixture rows on a disposable PostgreSQL instance and inserted zero on replay. The persisted count stayed at three.
The local Compose stack was rebuilt and passed the startup smoke test. The history route returned an empty list for an unconfigured source through the frontend proxy.

The overview now discovers stored sources for the selected index and plots the latest 252 closes with ECharts. The Java suite passed all six tests, including source discovery. Frontend lint, type checking, production build, two Vitest tests and three Chromium tests passed. The rebuilt Compose stack passed the smoke test, and Chromium confirmed the empty history message for both indices against the live API. The browser chart test used mocked synthetic closes.

## Online market history

The local Java scheduler now downloads the public FRED SP500 and NASDAQ100 close series at startup and daily at 21:30 America/New_York. CI disables external downloads. The adapter validates the expected series and dates, skips missing values, retries transient HTTP failures with bounded jitter, and preserves the first confirmed availability across repeat downloads. Corrections become separate revisions. The FRED CSV supplies a session date rather than an exact close timestamp. New York midnight encodes the date and the successful retrieval time records availability. Historical point-in-time training still needs independent release evidence. [S&P 500 series](https://fred.stlouisfed.org/series/SP500) and [Nasdaq 100 series](https://fred.stlouisfed.org/series/NASDAQ100)

On 5 December 2026, `./mvnw -B -ntp spotless:apply clean verify` passed five unit/MVC and four PostgreSQL integration tests. `actionlint .github/workflows/ci.yml`, Compose startup and `node scripts/compose-smoke.mjs` passed. The live startup imported 2,513 S&P 500 closes through 3 December and 6,773 Nasdaq 100 closes through 4 December. The history API returned 252 closes for each index, and Chromium rendered both charts from the live import. The daily cron is configured and the startup run was observed. A scheduled run at its normal wall-clock time has yet to be observed.

## Outstanding work

- Phase 2 remains open. Next work covers exchange calendars, provider freshness and failure status, historical macro vintages, canonical feature snapshots, and a read-only Python dataset reader. Quartz durability and missed-run recovery remain future work.
- Phases 3 and 4 cover chronological training, benchmark metrics, real native artifacts, ONNX Runtime Java and XGBoost4J adapters, Python-to-Java parity and trusted model promotion.
- The local overview now uses FRED by default when it is the only available source. Forecasts and performance figures remain unavailable. The contract tests generate synthetic values and exercise file structure and checksums.
- Verification used Linux x86-64 and WSL2. Windows PowerShell and ARM64 execution remain unverified. ESLint 9 emitted an upstream deprecation notice during installation.
