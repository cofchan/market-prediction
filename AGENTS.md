# AGENTS.md — US Stock Market Prediction Platform

## Mission
Build a reproducible research and forecasting web application for the US stock market. Start with S&P 500 and Nasdaq 100 indices (^GSPC and ^NDX); support 1, 3, 6 and 12-month horizons (21, 63, 126 and 252 trading sessions). Forecast probabilities and return ranges, not guaranteed prices. This is a research tool, not an automated trading system.

## Agent workflow
- Read this file and inspect the repository before changing code. Preserve existing user changes.
- For substantial tasks, present a short implementation plan, then implement incrementally. Ask before destructive changes, paid services, external deployment or major architecture changes.
- Do not stop at scaffolding: implement working vertical slices with tests and documentation. Do not invent data, test results or model performance.
- Run relevant checks after changes; report commands, outcomes, remaining risks and files changed. Never claim a check passed if it was not run.
- Maintain `docs/IMPLEMENTATION_STATUS.md` with completed work, outstanding tasks and known limitations; record significant architecture decisions in `docs/adr/`.

## Architecture and technology stack (mandatory)
- Java 25 LTS is the core language. Use a supported Spring Boot 3.x release, Maven Wrapper, Spring MVC, Bean Validation, Spring Data JPA/JDBC, Flyway, Actuator and OpenAPI. Use Quartz for durable scheduling when needed.
- Vue 3, strict TypeScript, Vite, Pinia, Vue Router and Apache ECharts.
- PostgreSQL is the system of record. Redis is optional; introduce it only for measured caching or coordination needs.
- Python 3.12 is restricted to offline research, feature validation, training, calibration, backtesting and model export. Use NumPy, Pandas, scikit-learn, XGBoost, LightGBM, statsmodels, arch, ONNX and appropriate converters.
- Production inference runs inside Java using ONNX Runtime Java and XGBoost4J. No Python HTTP service, subprocess or Python runtime in the Java production image. Unsupported models remain research-only until a verified Java inference implementation exists.
- Start with a modular Spring Boot monolith, not microservices or Kubernetes. Docker Compose provides local deployment; GitHub Actions provides CI. Support Windows/VS Code and Docker Desktop.
- Pin compatible dependency versions, Maven plugins, Python lockfile and npm lockfile. Verify Java 21 and native library compatibility on target OS/architecture; use Linux containers as the canonical runtime. Do not invent dependency versions.

### Component responsibilities and data flow
1. Java ingestion adapters fetch market and economic observations and persist validated, timestamped records in PostgreSQL.
2. Java feature service computes versioned point-in-time feature vectors; persist immutable feature snapshots with ordered schema and cutoff. Python training consumes these same snapshots through a read-only export or database role. Python reference calculations may verify, but must not silently redefine, features.
3. Python training jobs consume versioned datasets, perform chronological evaluation, fit models and export candidate artifacts plus metadata, metrics and golden fixtures. Run separately as an explicit CLI or training container, not inside an HTTP request.
4. Java model registry validates artifacts, checks compatibility and parity, and promotes approved candidates atomically. Java inference adapters load verified models and apply identical preprocessing, calibration and output transformations.
5. Java forecast service stores immutable predictions, exposes REST APIs and reconciles outcomes after label maturity. Vue consumes only the Java API.
6. Quartz orchestrates ingestion, feature generation, forecast and outcome reconciliation. Monthly training may initially be manually invoked; later automate through a separate trusted job runner with explicit status and artifact handoff. Never mount the Docker socket into the web application.

### Repository layout
```text
backend-java/
  pom.xml
  mvnw / mvnw.cmd
  src/main/java/com/stockpredictor/
    market/          # providers, ingestion, instrument metadata
    feature/         # canonical point-in-time feature pipeline
    model/           # registry, ONNX and XGBoost inference adapters
    forecast/        # orchestration and immutable forecasts
    backtest/        # imported evaluation results and queries
    risk/            # validated risk analytics
    scheduler/       # durable jobs
    config/          # security, configuration, observability
  src/main/resources/db/migration/
  src/test/
training-python/
  pyproject.toml
  src/stock_training/
    datasets/        # snapshot reader and schema validation
    features/        # reference feature checks
    models/          # baseline and candidate training
    validation/      # purged walk-forward evaluation
    export/          # native/ONNX artifacts and manifests
  tests/
frontend-vue/
  src/
  tests/
contracts/          # versioned feature, artifact and API schemas
fixtures/           # deterministic cross-language golden vectors
scripts/
docs/adr/
docs/IMPLEMENTATION_STATUS.md
.github/workflows/
compose.yaml
.env.example
README.md
AGENTS.md
```
Adapt to existing code rather than duplicating modules. Keep generated artifacts and large datasets outside Git.

## Java development standards
- Organise by domain; separate API DTOs, domain logic and persistence. Use constructor injection, immutable records for DTOs, explicit transaction boundaries and repository interfaces. Avoid circular dependencies and business logic in controllers.
- Use Java Time, UTC Instants and explicit exchange calendars. Use BigDecimal for monetary accounting and double/float for statistical computations with documented tolerances. Never use binary floating point for ledger balances.
- Use bounded executors, explicit HTTP timeouts, bounded retries with jitter and idempotent jobs. Do not retry permanent validation errors. Use database constraints and job locks to prevent duplicate forecasts.
- Use SLF4J structured logging, correlation IDs, Actuator health and metrics. Use RFC 9457 Problem Details for API errors. Never log secrets or entire sensitive payloads.
- Use Spotless or equivalent formatting, compiler warnings and static analysis (SpotBugs or equivalent). Keep public interfaces documented; avoid unnecessary abstraction and reflection.
- Use TA4J where appropriate, but verify indicator warm-up, precision and definitions against reference fixtures. Do not assume library defaults match Python.

## Python and frontend development standards
- Python: typed public interfaces, Ruff, mypy, pytest, deterministic seeds, explicit configuration and reproducible environments. No notebooks as the sole production training implementation. Provide CLI commands for dataset validation, training, evaluation and export.
- Vue: Composition API, typed API client, strict TypeScript, reusable accessible components, Pinia only for shared state. Keep forecasting calculations on the server. Use ESLint, typecheck, Vitest and Playwright. Generate or validate API types against OpenAPI.

## Model export and Java inference contract (mandatory)
- Implement a common Java inference interface with explicit model identifier, feature schema, prediction output and lifecycle. Provide separate ONNX Runtime and XGBoost4J adapters; select by manifest, not filename guessing.
- Export XGBoost using its native JSON/UBJSON model format compatible with the pinned XGBoost4J runtime. Do not use Python pickle/joblib as a Java deployment artifact. Verify actual compatibility in CI; native model export alone does not preserve external preprocessing or calibration.
- Export supported scikit-learn and LightGBM candidates to ONNX using verified converters and supported opsets. Validate operator support, input/output names, tensor shapes, class order, dtype and missing-value handling. Do not assume every estimator or quantile model converts correctly.
- Export separate models per instrument, horizon and target initially. Include preprocessing, imputation, scaling, class mapping, calibration, quantile transforms and ensemble weights either in the graph or in a versioned explicit Java-readable contract. Never apply a transformation twice. Reject unsupported transforms.
- Manifest must include model ID/version, instrument, horizon, target definition, artifact format, SHA-256, training cutoff, dataset/snapshot ID, ordered feature names/types/units, missing-value policy, feature schema version, preprocessing and calibration versions, output semantics, library versions, ONNX opset if applicable, validation metrics and creation time.
- Golden fixtures must contain representative feature vectors (including missing values and edge cases), expected raw outputs and final probabilities/returns from Python. Compare both adapters to Python references using documented per-output absolute/relative tolerances (start with 1e-5 absolute for probabilities, adjust only with evidence). Test feature order, class mapping, quantile ordering and calibration parity. Reject candidates failing parity or schema checks.
- Load only trusted artifacts from an allowlisted registry path; verify checksums and provenance, restrict permissions, bound resource usage and reject malformed manifests. Never load untrusted serialized objects. Close ONNX sessions/tensors and native XGBoost resources according to their lifecycle; bound concurrency and verify thread safety.
- Candidate lifecycle: trained → evaluated → exported → parity verified → approved → active → retired. Store artifacts immutably, promote atomically, keep last known good version, support rollback and audit all transitions. Failed loads must not replace the active model. No silent fallback to an unrelated model; explicitly identify baseline fallback or unavailable state.
- Do not expose GARCH or other research-only predictions as live Java inference until the recurrence/parameters and numerical parity are implemented and validated. An ONNX export is not proof of predictive quality.

## PostgreSQL design
- Flyway owns schema changes; disable automatic destructive schema generation. Use forward migrations, constraints, indexes and transactional writes. Test migrations against PostgreSQL with Testcontainers.
- Define tables for instruments, market observations, macro vintages, feature schemas, feature snapshots, dataset versions, model versions, evaluation runs, forecasts, realised outcomes and job executions. Store artifact URI/checksum and manifest metadata in the registry; use a versioned filesystem volume initially for artifact bytes.
- Enforce unique observation/vintage identities and forecast identities (instrument, cutoff, horizon, target, model version). Preserve historical revisions and forecast history. Index instrument/time and availability-time queries. Use read-only training credentials and a separate migration role where practical.
- Back up database and artifacts together; document restore and model rollback. Avoid introducing Redis as a second source of truth.

## Data acquisition and integrity
- Implement provider interfaces for a configurable market data provider (Yahoo Finance only if permitted and reliably accessible; do not rely on undocumented endpoints without documenting the risk) and FRED/ALFRED. Keep providers replaceable; do not imply free feeds are real-time or licensed for redistribution.
- Collect daily index prices, returns, VIX, Treasury yields, yield curve, inflation, unemployment and other justified indicators. Add earnings, valuation and sentiment only when reliable point-in-time history exists.
- Aim for history from 2000 onward where available. Never fabricate missing history or silently substitute another index.
- Store source, instrument, observation timestamp, availability timestamp, ingestion timestamp and revision/vintage when applicable. Use UTC internally and US exchange calendars for trading sessions.
- For economic releases, use historical vintages and actual release dates. If unavailable, exclude the feature from historical evaluation rather than using revised data as though it were known earlier.
- Validate duplicates, missing values, stale data, outliers and corporate actions where applicable. Do not forward-fill across unknown availability dates. Distinguish index price returns from total returns and ETF proxies.
- Cache responsibly, use retries with backoff and timeouts, and expose source failures and last successful update. Never silently fall back to synthetic data. Demo mode must be explicitly selected and prominently labelled.

## Forecasting and model design
- Begin with historical mean return, historical up-frequency and logistic regression baselines. Implement simple baselines directly in Java and validate against Python; export trained logistic regression to ONNX when supported. Add XGBoost and LightGBM classifiers/regressors; add GARCH for conditional volatility only after baseline validation.
- Define forward return as close[t+h]/close[t]-1. Features must be observable by the forecast cutoff; labels are available only after their horizon ends. Use separate models per instrument and horizon initially.
- Features may include lagged returns, moving-average ratios, RSI, realised volatility, drawdown, VIX and point-in-time macro indicators. Fit transformations and imputers on training data only.
- Estimate probability of positive return and return quantiles (e.g. 10th, 50th, 90th). Check quantile ordering and empirical coverage. Calibrate probabilities using separate chronological validation data. Do not call uncalibrated scores confidence levels.
- Distinguish terminal loss probability from peak-to-trough drawdown probability. Train and validate separate path-dependent targets for 10% corrections and 20% bear markets before exposing those metrics.
- Combine models only when validation supports it. Learn ensemble weights on past validation data; do not hard-code arbitrary weights as proven optimal. Keep LSTM and Transformers out of the MVP unless justified by evidence.
- Record random seeds, model version, feature schema, training cutoff, data version, hyperparameters and evaluation metrics. Never load untrusted serialized models.

## Backtesting — mandatory
- Use expanding or rolling walk-forward splits. Never randomly shuffle time-series observations.
- Purge training observations whose forward label ends at or after the validation/test forecast cutoff; apply an appropriate gap/embargo where needed. Verify this for every horizon.
- Tune hyperparameters and calibrate models only within training/validation periods. Reserve a final untouched chronological test period. Do not repeatedly tune against it.
- Report sample counts, date ranges, directional accuracy, balanced accuracy, Brier score, log loss, MAE, quantile coverage and benchmark comparisons as applicable. Account for overlapping horizon labels when estimating uncertainty.
- For simulated trading, specify execution timing (no same-close execution using that close's features), transaction costs, slippage, turnover, exposure and cash assumptions. Compare with buy-and-hold; report annualised return, volatility, Sharpe ratio and maximum drawdown only when meaningful.
- Evaluate stress periods including 2008, 2020 and 2022 when available and genuinely out of sample. Clearly identify periods that cannot be tested.
- If the model fails to beat a baseline, show that result and prefer the baseline where appropriate. Never promise a target accuracy or profitable strategy.

## REST API
Use versioned routes under `/api/v1`, typed request/response schemas, validation and consistent errors. Suggested endpoints:
- `GET /health` and `GET /ready` — service and dependency health.
- `GET /api/v1/markets` — supported instruments.
- `GET /api/v1/markets/{symbol}/history` — dated historical observations.
- `GET /api/v1/forecasts/{symbol}?horizon=63` — latest stored forecast.
- `GET /api/v1/backtests/{symbol}?horizon=63` — evaluation and benchmark results.
- `GET /api/v1/models` — model metadata and validation status.
- `GET /api/v1/data/status` — freshness and provider status.
- Training and ingestion should run as CLI or background jobs, not block HTTP requests. Protect any administrative job-trigger endpoints; make jobs idempotent and prevent concurrent duplicates.
- Persist forecasts with issue time, target horizon, model/data versions and eventual realised outcome. Never overwrite past forecasts with hindsight.

## Frontend requirements
- Responsive dashboard with instrument and horizon selectors, historical price chart, forecast return range, bullish/bearish probability, model version and data timestamp.
- Separate market overview, forecast, backtesting, risk and data/model status views.
- Show historical observations and forecasts with visibly different styles. Do not fabricate intermediate price paths from terminal quantiles; display horizon-specific intervals instead.
- Provide loading, empty, stale, unavailable and error states. Hide unsupported metrics rather than showing made-up numbers.
- Explain model limitations, benchmark performance and uncertainty in plain language. Use accessible contrast and keyboard navigation; do not rely solely on red/green colours.
- Display a research-only disclaimer. No buy/sell execution, broker credentials or personalised investment advice in the MVP.

## Security and operations
- Use environment variables for credentials; provide `.env.example` with placeholders. Never commit secrets, tokens, private datasets or real `.env` files.
- Validate inputs, restrict CORS, use parameterised database access, redact sensitive logs and avoid exposing stack traces. Bind local services to localhost by default; require authentication and TLS before public deployment.
- Use non-root containers, health checks, persistent database volumes and explicit migrations. Do not expose PostgreSQL or Redis publicly.
- Schedule daily ingestion after US market close with a configurable delay; skip incomplete sessions and handle holidays. Retraining cadence is configurable (start monthly); promote models only after validation.
- Use structured logs, job status, retry limits and model/data freshness monitoring. Do not silently replace a valid model with a failed training run.

## Testing and quality gates
- Java: Maven Wrapper verify, JUnit 5, Mockito, Spring MVC tests, Testcontainers PostgreSQL, formatting and static analysis. Test both native inference adapters inside the canonical Linux container and document supported platforms.
- Python: pytest, Ruff and mypy (configure scope explicitly). Frontend: ESLint, TypeScript typecheck, Vitest, Playwright and production build.
- Contract tests: validate manifest and feature schemas, compare Java and Python feature calculations, test native model export/load, raw and calibrated prediction parity, artifact tampering, unsupported opsets, wrong class order, missing features and atomic rollback.
- Test scheduling across US daylight-saving changes, holidays, concurrent jobs, retries and partial provider failures. Test API compatibility and migration from the previous schema.
- CI stages: Java build/unit/integration tests; Python lint/tests/export fixtures; cross-language parity tests; frontend lint/typecheck/tests/build; Compose smoke test. Use deterministic offline fixtures by default. Run dependency and container vulnerability scans; document exceptions. Do not mark CI successful without actual execution.
- Test feature alignment, release-date joins, label maturity, purged splits, missing/stale data, probability bounds, quantile ordering, persistence and API error handling.
- Include deterministic synthetic fixtures for offline tests; mark them as synthetic. Mock network calls in default CI; make live provider smoke tests opt-in.
- Include an integration test for ingestion → features → training → forecast → API. Add a browser smoke test for the main dashboard where feasible.
- CI must run checks and builds on pull requests. Document exact runnable commands in README; do not assume commands exist before implementing them.

## Phased implementation and acceptance gates
### Phase 1 — Foundation
Bootstrap Maven/Spring Boot, Python CLI, Vue, PostgreSQL, Flyway, Compose, CI and versioned contracts. Deliver health/readiness endpoints and a working dashboard shell. Gate: clean documented local startup, migrations and offline CI checks.
### Phase 2 — Data and canonical features
Implement Java provider adapters, point-in-time storage, exchange calendar, quality checks and feature snapshots. Deliver a Python snapshot reader. Gate: reproducible datasets, release-date and feature parity tests, explicit stale/error states.Data : download the data automatically per day from online.
### Phase 3 — Baseline vertical slice
Implement Java historical baselines and Python logistic regression with purged walk-forward validation for S&P 500 at 21 sessions. Export supported logistic regression to ONNX and run Java inference. Deliver historical charts, stored forecasts and benchmark results. Gate: end-to-end offline test, genuine evaluation metrics and ONNX parity.
### Phase 4 — Native machine learning
Train XGBoost and LightGBM candidates, export XGBoost native format and supported ONNX models. Implement both Java adapters, registry, promotion and rollback. Add calibration and return quantiles. Gate: golden-vector parity, leakage tests, untouched test evaluation and baseline comparison. Do not promote inferior candidates merely because they are complex.
### Phase 5 — Market and horizon expansion
Add Nasdaq 100 and 63/126/252-session horizons. Introduce point-in-time macro features, validated ensembles and correction/bear-market targets. Gate: separate evaluation per instrument/horizon/target, uncertainty coverage and verified Java support. Unsupported metrics remain hidden.
### Phase 6 — Operations
Add Quartz schedules, forecast outcome reconciliation, model monitoring, separate training job runner, audit history, backup/restore and deployment documentation. Gate: restart/recovery, duplicate-job prevention, stale-data handling, rollback and production image without Python.
### Phase 7 — Optional extensions
Individual stocks, ETFs, portfolio analytics and alerts only after core validation. No automated trading without a separate approved design.

At each phase update IMPLEMENTATION_STATUS.md with completed work, actual commands/results, blockers, decisions and next steps. Do not skip gates or claim completion for scaffolding. Obtain approval for paid providers, external deployment and architectural deviations.

## Definition of done
A feature is complete when its implementation, tests, error handling and documentation are present; relevant checks have actually run; and limitations are disclosed. The MVP must run locally using documented commands, ingest supported market data, produce reproducible forecasts, expose benchmark backtests and render them in the web UI. If external data or dependencies are unavailable, report the blocker and provide an explicitly labelled offline test path. Do not present unvalidated forecasts as production-ready.

The production acceptance test must demonstrate Java-only inference from a Python-exported, validated artifact, with matching reference outputs and no Python runtime dependency.
