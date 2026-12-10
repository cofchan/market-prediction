# ADR 0003 — Point-in-time storage in PostgreSQL

Accepted. An observation records three separate times: when it was measured, when a forecaster could have known it and when it entered the database. Market observations and macro releases retain source and revision identity. A feature computation must screen observations by availability before joining or aggregating them. An unknown historical availability time excludes that datum from historical evaluation.

A feature snapshot is identified by instrument, cutoff and feature schema version. The dataset version binds an ordered snapshot index by digest. A forecast references the exact feature snapshot and model version, with foreign keys checking the instrument, cutoff, horizon and target. Outcomes have their own records after maturity. Phase 1 defines storage and uniqueness constraints. Later services must enforce append-only writes, replay and promotion transactions.

Flyway and the application use the same credentials in local Compose. A public deployment design must assign narrower application, migration and read-only research roles.

## Phase 2 implementation

FRED close CSV rows use exchange-local midnight to represent the supplied session date and first successful retrieval to establish availability. The online adapter validates dates against the shared US equity calendar. The calendar uses New York exchange time, observes regular and early closes, and lists known extraordinary closures from 2000. Future extraordinary closures require a calendar update. Some FRED graph rows carry values on exchange holidays. The importer excludes those dates from new captures. [NYSE hours and calendars](https://www.nyse.com/markets/hours-calendars) · [Cboe special closure dates](https://datashop.cboe.com/faqs)

ALFRED observations store a provider vintage date and become eligible at the start of the following New York day. This uses recorded vintage dates and deliberately loses same-day information when the provider supplies no release clock. Archive-wide sentinel dates and rows that appear to precede their observation date are excluded. Online macro ingestion requires an explicit API key.

Java builds a snapshot inside a repeatable-read transaction with one price source, 21 consecutive completed sessions and age-limited macro inputs as of the same cutoff. Capture replay keeps the original observation identities and values. The JSON provenance records all selected revisions, including nonnumeric macro revisions when the provider marks an observation missing. PostgreSQL's snapshot uniqueness constraint prevents competing writes for the instrument, cutoff and schema. Online jobs use a session advisory lock so two backend instances cannot refresh simultaneously.

The offline Java export selects one snapshot per session and registers the SHA-256 of the exact bytes in `dataset_versions`. Those bytes carry the schema, ordered vectors and provenance. Python verifies and reads them without database access. The export contains features only. Future datasets with labels require a separate versioned training contract.
