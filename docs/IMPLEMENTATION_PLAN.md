# Implementation plan

The first delivery is a local research dashboard backed by a Java 21 modular monolith and PostgreSQL. Later phases add observations, reproducible evaluation and eventually validated forecasts.

| Phase | Delivery and sequence | Acceptance evidence |
| --- | --- | --- |
| 1. Foundation | Pin toolchains and dependencies. Run Flyway before serving requests. Add database-backed market metadata, liveness and readiness, OpenAPI, a Vue dashboard with availability states, an offline Python contract validator and the initial model bundle contract. Wire PR validation and build local images. | Clean Compose startup, migration assertions on PostgreSQL, typed client drift check, dashboard browser smoke, offline Java/Python tests and scan results. |
| 2. Data and features | Choose permitted providers and configure bounded fetches. Persist daily index closes and vintage macro releases. Implement an exchange calendar, freshness checks, availability-time joins and immutable feature snapshots. Export canonical snapshots to Python read-only. | Recorded inputs reproduce snapshot IDs and values. Tests cover DST, holidays, revision joins, stale data and parity with Python reference calculations. |
| 3. Baselines | Use ^GSPC at 21 sessions. Implement matured-label historical mean and up-frequency in Java. Train logistic regression offline with purged chronological splits. Export ONNX and compare raw and final Java outputs. Store predictions and outcomes and expose benchmark results to Vue. | End-to-end ingestion-to-API test. Genuine chronological evaluation, separate calibration and test windows, benchmark scores and ONNX parity. |
| 4. Native models | Export XGBoost JSON/UBJSON and verified LightGBM ONNX. Validate graph interfaces, golden vectors and checksums before registry approval. Add calibrated probabilities and ordered quantiles. Implement atomic activation and rollback with audit. | Both adapters pass Python parity in Linux Java 21, including missing inputs and tampering cases. Untouched-test metrics, coverage and baseline comparisons inform promotion. |
| 5. Coverage expansion | Evaluate ^NDX and 63/126/252-session horizons separately. Add point-in-time macro inputs only with availability evidence. Fit ensembles and path-dependent correction targets only when chronological validation supports them. | Evidence per instrument, horizon and target, overlapping-label uncertainty assessment and Java parity for every offered output. |
| 6. Operations | Add Quartz ingestion after exchange close and outcome reconciliation after maturity. Run training independently. Add monitoring, backup/restore and promotion audit. | Recover from restart and provider failure without duplicate work. Exercise rollback and restoration. Prove Java-only inference in the production image. |
| 7. Optional | Evaluate equities, ETFs, portfolio analytics and alerts against validated core contracts. | Separate design and acceptance criteria for each extension. |

From Phase 3 onward, forward returns use close[t+h]/close[t]-1. Purging removes labels ending at or after the first cutoff in the next split. Reports include sample counts, date ranges, relevant probability and return metrics and available out-of-sample stress periods. Trading simulation requires its own execution and cost assumptions.

Phase 2 starts only after the Phase 1 gate passes. Public deployment and paid feeds require approval.

## Phase 1 work order

1. Establish Java 21, Python 3.12 and Node 22 builds. Commit the wrapper and lockfiles. Document how Docker Desktop users start the Linux stack.
2. Add PostgreSQL constraints for source identities, vintages, feature schemas, dataset versions, model state and issued forecasts. Exercise Flyway against PostgreSQL with Testcontainers.
3. Serve instrument metadata through Spring MVC and JDBC. Put database health in readiness and process state in liveness. Verify the difference by stopping PostgreSQL while Spring stays up.
4. Check in the market response schema and generate the Vue client types. Implement the market selector, horizon selector and research routes. Verify loading, empty and error behavior with deterministic browser responses. Compare the actual Java response schema through the Compose proxy.
5. Define feature and model schemas and a shared Java inference interface. Validate manifest components and golden outputs in the offline Python CLI. Keep native loading and model approval gated until validated adapters exist.
6. Build and start the three Compose services. Confirm that the containers run unprivileged and that the backend runtime has Java 21 and no Python. Run the local quality gates and dependency/image scans. Record actual results and any open gates in the implementation status.

## Phase 2 work order

1. Import authorized daily-close files in a Java command and serve source-specific history at an explicit availability cutoff. Verify repeat imports, revision conflicts and point-in-time queries against PostgreSQL.
2. Refresh market closes automatically from the online source each day. Add configurable Java market and FRED/ALFRED providers with bounded fetches, provenance, freshness and quality checks. Verify the exchange calendar with holiday, early close and daylight-saving fixtures. Accept macro records into research datasets only when historical availability can be established.
3. Define ordered feature schemas and compute immutable feature snapshots in Java. Bind dataset versions to ordered snapshot identities and expose a read-only offline export.
4. Validate snapshot manifests in Python, compare reference calculations and test reproducibility, stale-data handling and revision-aware joins. Connect the Vue history chart to a configured source and expose provider status. Close Phase 2 only after the documented data and feature checks pass.
