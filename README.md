# US Market Research

A local research application for the S&P 500 and Nasdaq 100. The dashboard serves stored daily closes and online provider status. Java captures point-in-time features for offline research. Forecasts and model performance await chronological evaluation and inference validation.

Phase 1 passed local functional and security checks. Hosted CI verification remains pending. [Implementation status](docs/IMPLEMENTATION_STATUS.md)

## Java version

`AGENTS.md` sets Java 25 LTS as the project default. The Phase 1 delivery request explicitly selected Java 21, so the Maven build, Compose backend image and CI use Java 21 for this phase. [Runtime and topology decision](docs/adr/0001-runtime-and-topology.md)

The backend uses Spring Boot 4.1.3. The approved Spring Boot upgrade supplies the Spring Framework fixes for the two findings in the original backend image. [Implementation status](docs/IMPLEMENTATION_STATUS.md)

## Start locally

Install Docker with Compose v2 or Docker Desktop with Linux containers. From the repository root, copy `.env.example` to `.env` (`cp .env.example .env` in Bash or `Copy-Item .env.example .env` in PowerShell) and set `MARKET_DB_PASSWORD` to a local-only password. Then run:

```text
docker compose up --build --wait --wait-timeout 180
```

Open the dashboard at http://127.0.0.1:8081. The backend publishes liveness at http://127.0.0.1:8080/health, PostgreSQL-aware readiness at http://127.0.0.1:8080/ready, the catalog at http://127.0.0.1:8080/api/v1/markets and OpenAPI at http://127.0.0.1:8080/v3/api-docs. The database stays on the Compose network. Flyway applies migrations before the application starts serving requests.

Run `docker compose down` to stop the stack and retain the database volume. After initial database creation, changing the environment variable alone does not rotate the persisted password.

## Automatic market history

The local Compose backend downloads FRED closes at startup and at 9:30 p.m. New York time on each exchange session by default. The scheduler excludes incomplete sessions and skips regular holidays, known extraordinary closures and weekends. The market overview discovers the `fred` source and plots the most recent 252 stored sessions for each index. Downloads run in the Java background scheduler. The market catalog and dashboard can start while the first download is in flight. Reload the overview after the import completes. [S&P 500 series](https://fred.stlouisfed.org/series/SP500) · [Nasdaq 100 series](https://fred.stlouisfed.org/series/NASDAQ100)

Set `MARKET_FRED_ENABLED=false` and leave `FRED_API_KEY` blank in `.env` for offline operation. Change `MARKET_FRED_CRON` to override the Spring six-field cron expression in New York time. Choose a time after the regular 4 p.m. close. The [Data and models view](http://127.0.0.1:8081/status) and `GET /api/v1/data/status` show the latest observation date, last successful refresh and enabled, stale, unavailable or failure states. FRED can publish with a delay and limits S&P 500 coverage to ten years. Redistributing the source data requires checking the series terms. Both charts show price-index closes in index points.

FRED supplies a session date, represented in storage as midnight in New York, and the app records download time as the first confirmed availability. Historical release clocks must be established separately before these rows can be used for historical point-in-time evaluation.

## Optional historical close import

Use a UTF-8 CSV from a source you are authorized to use. Supply actual observation and availability timestamps in UTC. The importer accepts the exact header below and comma-delimited, unquoted fields. Use `^GSPC` or `^NDX` and one stable source identifier per feed. Supply a new revision identifier for each correction. The same revision can be imported again if its values match. A conflicting revision rolls back the batch.

```text
symbol,source,observed_at,available_at,revision,close
```

With the local stack running, replace `/absolute/path/to/closes.csv` with the path to your file. Ensure that the container user can read the mounted file.

```sh
docker compose build backend
docker compose run --rm --no-deps -v "/absolute/path/to/closes.csv:/import/closes.csv:ro" backend --spring.main.web-application-type=none --market.import=/import/closes.csv
docker compose up -d --wait
docker compose restart frontend
```

Query stored history with `GET /api/v1/markets/%5EGSPC/history?source=YOUR_SOURCE` on port 8080. The optional `cutoff` is an ISO-8601 instant and defaults to the current time. `limit` defaults to 252 and accepts 1–5000 observations. The API selects the most recently available revision per observation at the cutoff and returns ascending observation times. For a manual import use a source other than `fred`, which is reserved for the online provider. The market overview discovers sources with stored closes for the selected index and plots the most recent 252 observations from the selected source. Reload the page after importing a file. An empty source catalog displays an explanation. The file adapter trusts the supplied source timestamps. Feature generation checks the exchange calendar, uses one source, and requires a contiguous window of 21 completed sessions.

## Macro vintages and canonical features

Set the optional `FRED_API_KEY` in `.env` and recreate the backend to enable ALFRED. The same daily job refreshes VIX, 10-year and 2-year Treasury yields, CPI and unemployment vintages. Each ALFRED vintage becomes eligible at midnight in New York after the provider's vintage date has elapsed. This conservative date-based rule accounts for the API's lack of an intraday release timestamp. Observations whose availability cannot be established are skipped. [FRED API keys](https://fred.stlouisfed.org/docs/api/api_key.html) · [Real-time periods](https://fred.stlouisfed.org/docs/api/fred/realtime_period.html)

The ordered `daily-v1` schema uses the one- and five-session price returns, the ratio of the last close to the trailing 20-session mean minus one, sample standard deviation of 20 simple daily returns annualised by √252, VIX, 10-year yield, the 10-year minus 2-year spread, CPI and unemployment. VIX and yield inputs expire after seven calendar days, and CPI and unemployment after 75. Both yield observations must share a date to calculate the spread. Missing macro values are exported as null. A missing session or a one-session price change above 50% in magnitude blocks snapshot creation. [Point-in-time storage decision](docs/adr/0003-point-in-time-storage.md)

### Export and validate snapshots

Use stored snapshots for online captures, or add `--feature.capture` to generate missing historical cutoffs at 23:59:59 New York time from an authorised source with historical availability timestamps. Replace the example source and dates with the ones you imported. The export selects the earliest captured cutoff per session for the requested instrument and source, up to 5,000 snapshots. The digest identifies the exact export bytes, including feature order and input revisions. A new export can have a different digest if you add earlier captures to its range.

```sh
docker compose run --name market-snapshot-export --no-deps backend --spring.main.web-application-type=none --feature.capture --feature.export=/tmp/daily-v1.json --feature.symbol='^GSPC' --feature.source=YOUR_SOURCE --feature.from=2024-01-01 --feature.through=2024-12-31
mkdir -p artifacts
docker cp market-snapshot-export:/tmp/daily-v1.json ./artifacts/daily-v1.json
docker rm market-snapshot-export
cd training-python
uv run --locked stock-training validate-snapshots ../artifacts/daily-v1.json --contracts ../contracts --sha256 PASTE_LOGGED_SHA256
```

Keep the exported dataset and the logged digest together outside Git. Python reads the exported file without database credentials. If the export reports no captured sessions, check that the source has 21 consecutive completed sessions available by a requested cutoff. A fresh FRED download supplies chart history, but its first download timestamp only supports cutoffs at or after the recorded retrieval time. The deterministic offline integration test creates and exports two synthetic snapshots without contacting providers.

## Development checks

Run the blocks from the repository root in separate shells. Dependency installation and first-time container/browser pulls require network access. Tests use local PostgreSQL and deterministic fixtures without live market providers.

**Backend** requires JDK 21, Docker and unzip on Unix-like hosts. In Windows PowerShell use `.\mvnw.cmd` in place of `./mvnw`.

```sh
cd backend-java
./mvnw -B -ntp verify
```

To pass a synthetic export from Java into the Python parity test, set `PHASE2_TEST_DATASET_DIR` to the same empty absolute directory in both shells before running Java verification and Python pytest.

For tests without a Docker daemon, use `./mvnw -B -ntp -DskipITs verify`. This skips PostgreSQL integration coverage.

**Frontend** requires Node 22.22.1 and npm 9.5 or newer. For interactive development use `npm run dev` after installation and keep the backend running at port 8080.

```sh
cd frontend-vue
npm ci
npm run api:generate
git diff --exit-code -- src/api-schema.ts
npm run lint
npm run typecheck
npm test
npm run build
npx playwright install chromium
npm run test:e2e
```

On Linux CI, use `npx playwright install --with-deps chromium`. On hosts without Playwright browser support, the matching `mcr.microsoft.com/playwright:v1.57.0-noble` container runs the same tests.

**Offline research tooling** requires uv 0.9.18 and Python 3.12.12. Install Python with `uv python install 3.12.12` if needed. Keep the interpreter in persistent storage because the virtual environment links to it. The cross-language benchmark test also uses JDK 21 on PATH.

```sh
cd training-python
uv sync --locked
uv run --locked ruff format --check
uv run --locked ruff check
uv run --locked mypy
uv run --locked pytest
uv run --locked stock-training validate-bundle --help
```

The CLI validates offline deployment bundle metadata and digests. Training, evaluation and model export commands arrive with the phases that implement them. Python is outside the Java runtime image.

**Local stack smoke** requires the running Compose stack and Node 22 for the test harness.

```sh
node scripts/compose-smoke.mjs
```

CI builds and tests on pull requests and scans dependencies and local deployment images. Hosted deployment is outside Phase 1.

## Documentation

- [Application usage menu](docs/APPLICATION_USAGE.md)
- [Implementation plan](docs/IMPLEMENTATION_PLAN.md)
- [Implementation status](docs/IMPLEMENTATION_STATUS.md)
- [Runtime and topology decision](docs/adr/0001-runtime-and-topology.md)
- [Model boundary decision](docs/adr/0002-model-boundary.md)
- [Point-in-time storage decision](docs/adr/0003-point-in-time-storage.md)
- [Versioned contracts](contracts/README.md)

### Evaluate the 21-session historical baselines

From `backend-java`, build with `./mvnw compile` and run:

```sh
java -cp target/classes com.stockpredictor.backtest.HistoricalBaseline /path/to/gspc-first-publications.csv
```

Supply a CSV with header `session,close,available_at`, one first-published
S&P 500 index close per exchange date from a single source. Dates use
YYYY-MM-DD and availability uses an ISO instant. Preserve documented original
availability when preparing the file. The benchmark uses a 21:30 New York
cutoff, skips late starting closes and missing target closes, and scores
expanding historical mean return and up-frequency once a prior label has
matured. A flat return counts as non-positive. Output gives scored session
count, Brier score and mean absolute error in fractional return units.
The overlapping evaluation windows share observations.

### Train the S&P 500 logistic research candidate

From `training-python`, run the following on an immutable Java snapshot export.
Supply its recorded digest and a new output directory whose parent exists.

```sh
uv run --locked stock-training train-logistic "$DATASET" --sha256 "$DIGEST" --contracts ../contracts --output "$CANDIDATE"
```

The trainer uses the four required price features and labels positive 21-session
returns. It drops windows with missing intermediate snapshots, uses each
endpoint snapshot's close, and conservatively treats the endpoint cutoff as
label availability. Two expanding validation folds precede a final 20% test
block. Each fit purges overlapping labels and fits its own scaler. The report
includes training and test counts, cutoff dates and Brier scores for logistic
regression and historical up-frequency. The evaluation uses overlapping labels.
The ONNX graph includes scaling. Outputs are uncalibrated model probabilities.

After building the backend, verify a trusted local candidate from the repository root:

```sh
java -Dloader.main=com.stockpredictor.model.LogisticParity -cp backend-java/target/market-prediction-0.1.0.jar org.springframework.boot.loader.launch.PropertiesLauncher "$CANDIDATE"
```

The check verifies the artifact digest, ordered features, class mapping and
both class probabilities against Python at an absolute tolerance of 0.00001.
