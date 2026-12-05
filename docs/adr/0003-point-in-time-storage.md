# ADR 0003 — Point-in-time storage in PostgreSQL

Accepted. An observation records three separate times: when it was measured, when a forecaster could have known it and when it entered the database. Market observations and macro releases retain source and revision identity. A feature computation must screen observations by availability before joining or aggregating them. An unknown historical availability time excludes that datum from historical evaluation.

A feature snapshot is identified by instrument, cutoff and feature schema version. The dataset version binds an ordered snapshot index by digest. A forecast references the exact feature snapshot and model version, with foreign keys checking the instrument, cutoff, horizon and target. Outcomes have their own records after maturity. Phase 1 defines storage and uniqueness constraints. Later services must enforce append-only writes, replay and promotion transactions.

Flyway and the application use the same credentials in local Compose. A public deployment design must assign narrower application, migration and read-only research roles.
