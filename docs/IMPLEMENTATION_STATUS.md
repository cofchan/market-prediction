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

## Phase 2 data and canonical features

The Java refresh uses an exchange-session calendar, bounded provider requests and a PostgreSQL advisory lock. Startup can backfill history. Scheduled runs skip weekends and closures and refresh after the configured New York time. FRED graph values on non-session dates are excluded. The provider status endpoint and dashboard report freshness, failures, observation dates and the last successful refresh for each series.

Migration V3 adds refresh status, snapshot input provenance, indexes and the ordered `daily-v1` schema. The optional ALFRED adapter preserves revisions for VIX, two Treasury yields, CPI and unemployment. A vintage is eligible only after its recorded day has elapsed. Java captures nine ordered features using one price source, 21 consecutive sessions, cutoff-aware input selection and age limits. Each immutable snapshot keeps the price revisions and macro vintages used.

The Java CLI builds historical snapshots from supplied availability evidence and exports a content-addressed dataset. The Python CLI validates the export digest, schema, feature order, cutoff ordering and provenance. CI exercises a real Java-produced synthetic export in Python on pull requests. [Dataset usage](../README.md#export-and-validate-snapshots) · [Storage decision](adr/0003-point-in-time-storage.md)

The existing Java 21 and Spring Boot 4.1.3 decisions remain in effect. The Phase 2 runtime build applies the Ubuntu glibc security update identified by the blocking image scan. [Ubuntu security notice](https://ubuntu.com/security/notices/USN-9730-1)

### Phase 2 verification on 10 December 2026

| Command or check | Observed outcome |
| --- | --- |
| `./mvnw -o -B -ntp spotless:apply clean verify` on Temurin 21.0.13.1 | Nine unit and MVC tests and six PostgreSQL 17.12 integration tests passed. Flyway applied V1–V3 on a clean database. Spotless and SpotBugs passed. |
| `uv sync --locked`, Ruff format and lint, mypy, pytest and `stock-training validate-snapshots` on Python 3.12.12 | Six tests passed with `PHASE2_TEST_DATASET_DIR` set. Python verified a two-row Java integration export, including ordered features, a cutoff-dependent CPI revision and missing-value handling. The separate Compose import and export commands produced three synthetic snapshots and the Python CLI verified their logged digest. |
| `npm run api:generate`, `npm run lint`, `npm run typecheck`, `npm test`, `npm run build` and `npm run test:e2e` | API types generated from the checked-in contract. Lint, types and build passed. Two Vitest tests and four Chromium tests passed. Chromium ran in the matching Playwright Docker image. |
| `docker compose up --build --wait` and `node scripts/compose-smoke.mjs` in an isolated project | Health, readiness, the catalog, the status API, the SPA and the live OpenAPI contract passed. The Java 21 runtime ran as UID 10001 without Python. During a database outage, liveness returned 200 and readiness and the catalog returned 503. The smoke test passed again after recovery. |
| Live FRED refresh with a temporary 20-second cron | Both series advanced their last successful refresh timestamps and returned 252 closes each. Each provider reported 9 December as the latest observation and correctly marked it stale after the 10 December close. The configured default cron remains 21:30 New York time. |
| Trivy 0.69.3 dependency and Compose image scans at HIGH/CRITICAL | Dependency, frontend and PostgreSQL image scans passed. The initial backend image had three findings for Ubuntu glibc packages. After upgrading those packages to `2.39-0ubuntu8.13`, the rebuilt backend image scan reported zero HIGH/CRITICAL findings in the OS and application archive. |

Hosted GitHub Actions has yet to run for these changes.

## Outstanding work

- Live ALFRED download requires a FRED API key. Offline verification covers archived release dates, changes between vintages and exclusion of values that were unavailable at a cutoff.
- The public close graph records availability at first retrieval. Historical feature coverage needs a source with independently supported historical availability. The session calendar needs maintenance for future extraordinary closures. Quartz durability and missed-run recovery remain Phase 6 work.
- Phases 3 and 4 cover chronological training, benchmark metrics, real native artifacts, ONNX Runtime Java and XGBoost4J adapters, Python-to-Java parity and trusted model promotion.
- The local overview now uses FRED by default when it is the only available source. Forecasts and performance figures remain unavailable. The contract tests generate synthetic values and exercise file structure and checksums.
- Verification used Linux x86-64 and WSL2. Windows PowerShell and ARM64 execution remain unverified. ESLint 9 emitted an upstream deprecation notice during installation.

### Phase 3 started — historical benchmarks

Added the S&P 500 historical mean return and positive-return frequency benchmark
CLI and its input specification in README. The Java test checks strict label
availability at the forecast cutoff. A Python reference test compares the Java
CLI output against independent expanding-window calculations on 52 synthetic
sessions spanning a holiday and the daylight-saving transition.

On 19 December 2026, `mvn -o -B -ntp test -Dtest=HistoricalBaselineTest` passed
one test. Ruff formatting and lint ran on the new Python test. Its reference
check passed by direct invocation using system Python and javac. The project
Python 3.12 interpreter link was broken. Spotless failed on the system JDK 25
with a javac API incompatibility. The full CI suite was not verified.

Phase 3 remains open. The benchmark input requires evidence of historical
availability. Real out-of-sample evaluation, integration with immutable snapshot
exports, logistic regression, ONNX parity, stored forecasts and API/dashboard
delivery remain outstanding. Synthetic parity checks provide no market
performance estimate.

### Local toolchain repair

On 19 December the workspace Python environment was rebuilt with uv 0.9.18,
the existing lockfile and Python 3.12.12 in persistent, ignored local storage.
For this Linux checkout, run the following from the repository root to select
the installed tools in a new shell:

```sh
export JAVA_HOME="$PWD/.local-tools/jdk21"
export PATH="$JAVA_HOME/bin:$PWD/.local-tools/unzip-package/usr/bin:$PWD/.local-tools:$PATH"
export UV_PYTHON_INSTALL_DIR="$PWD/.local-tools/python"
```

The Maven Wrapper uses unzip to download the ZIP matching its pinned digest.
The Python CI job now selects JDK 21 for the benchmark comparison. Ruff format,
Ruff lint and strict mypy passed. All seven pytest tests passed with the Java
integration export supplied through PHASE2_TEST_DATASET_DIR.

On Temurin 21.0.13.1, `./mvnw -B -ntp spotless:apply clean verify` passed
ten unit/MVC tests, six PostgreSQL integration tests, Spotless and SpotBugs.

### Phase 3 logistic research export and Java parity

On 19 December the offline PostgreSQL integration test ingested 185 deterministic
synthetic S&P 500 closes and exported 165 canonical snapshots. The Python
`train-logistic` CLI verified the dataset digest, created 21-session labels,
ran two purged expanding-window folds and a final chronological holdout, then
exported a scaled ONNX logistic classifier, contract-validated manifest,
evaluation report and golden probabilities. The packaged Java parity CLI
matched both class probabilities for eight Python reference rows within 1e-5
absolute tolerance using ONNX Runtime 1.32.0. The workflow now runs the same
Java export → Python training → Java parity steps on pull requests.

`./mvnw -o -B -ntp spotless:apply clean verify` passed 10 unit/MVC and seven
PostgreSQL integration tests, Spotless and SpotBugs. Ruff, strict mypy and all
eight Python tests passed. See README for the training and parity commands.

Evidence-backed historical price snapshots, live candidate approval, issuance
and storage of forecasts, and forecast/backtest dashboard delivery remain open.
Synthetic evaluation metrics verify the implementation only.
