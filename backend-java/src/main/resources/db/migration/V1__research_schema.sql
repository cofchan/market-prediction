CREATE TABLE instruments (
    symbol text PRIMARY KEY,
    name text NOT NULL,
    exchange_timezone text NOT NULL
);

CREATE TABLE market_observations (
    instrument text NOT NULL REFERENCES instruments,
    source text NOT NULL,
    observed_at timestamptz NOT NULL,
    available_at timestamptz NOT NULL CHECK (available_at >= observed_at),
    ingested_at timestamptz NOT NULL DEFAULT now() CHECK (ingested_at >= available_at),
    revision text NOT NULL,
    close numeric NOT NULL CHECK (close > 0 AND close < 'Infinity'::numeric),
    PRIMARY KEY (instrument, source, observed_at, revision)
);
CREATE INDEX market_availability ON market_observations (instrument, available_at);
CREATE INDEX market_observation_time ON market_observations (instrument, observed_at);

CREATE TABLE macro_vintages (
    source text NOT NULL,
    series text NOT NULL,
    observation_date date NOT NULL,
    vintage text NOT NULL,
    available_at timestamptz NOT NULL,
    ingested_at timestamptz NOT NULL DEFAULT now() CHECK (ingested_at >= available_at),
    value numeric,
    PRIMARY KEY (source, series, observation_date, vintage)
);
CREATE INDEX macro_availability ON macro_vintages (series, available_at);

CREATE TABLE feature_schemas (
    version text PRIMARY KEY,
    ordered_features jsonb NOT NULL CHECK (jsonb_typeof(ordered_features) = 'array')
);
CREATE TABLE feature_snapshots (
    id text PRIMARY KEY,
    instrument text NOT NULL REFERENCES instruments,
    cutoff timestamptz NOT NULL,
    schema_version text NOT NULL REFERENCES feature_schemas,
    feature_values jsonb NOT NULL CHECK (jsonb_typeof(feature_values) = 'array'),
    UNIQUE (instrument, cutoff, schema_version),
    UNIQUE (id, instrument, cutoff)
);
CREATE TABLE dataset_versions (
    id text PRIMARY KEY,
    schema_version text NOT NULL REFERENCES feature_schemas,
    snapshot_index_sha256 text NOT NULL CHECK (snapshot_index_sha256 ~ '^[0-9a-f]{64}$'),
    created_at timestamptz NOT NULL
);
CREATE TABLE model_versions (
    model_id text NOT NULL,
    version text NOT NULL,
    instrument text NOT NULL REFERENCES instruments,
    horizon integer NOT NULL CHECK (horizon IN (21, 63, 126, 252)),
    target text NOT NULL,
    dataset_id text NOT NULL REFERENCES dataset_versions,
    artifact_uri text NOT NULL,
    artifact_sha256 text NOT NULL CHECK (artifact_sha256 ~ '^[0-9a-f]{64}$'),
    manifest jsonb NOT NULL CHECK (jsonb_typeof(manifest) = 'object'),
    state text NOT NULL CHECK (state IN ('TRAINED', 'EVALUATED', 'EXPORTED', 'PARITY_VERIFIED', 'APPROVED', 'ACTIVE', 'RETIRED')),
    PRIMARY KEY (model_id, version),
    UNIQUE (model_id, version, instrument, horizon, target)
);
CREATE UNIQUE INDEX one_active_model ON model_versions (instrument, horizon, target)
    WHERE state = 'ACTIVE';
CREATE TABLE evaluation_runs (
    id text PRIMARY KEY,
    model_id text NOT NULL,
    model_version text NOT NULL,
    dataset_id text NOT NULL REFERENCES dataset_versions,
    evaluated_at timestamptz NOT NULL,
    results jsonb NOT NULL CHECK (jsonb_typeof(results) = 'object'),
    FOREIGN KEY (model_id, model_version) REFERENCES model_versions
);
CREATE TABLE forecasts (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    instrument text NOT NULL REFERENCES instruments,
    cutoff timestamptz NOT NULL,
    issued_at timestamptz NOT NULL CHECK (issued_at >= cutoff),
    horizon integer NOT NULL CHECK (horizon IN (21, 63, 126, 252)),
    target text NOT NULL,
    model_id text NOT NULL,
    model_version text NOT NULL,
    feature_snapshot_id text NOT NULL,
    prediction jsonb NOT NULL CHECK (jsonb_typeof(prediction) = 'object'),
    UNIQUE (instrument, cutoff, horizon, target, model_id, model_version),
    FOREIGN KEY (model_id, model_version, instrument, horizon, target)
        REFERENCES model_versions (model_id, version, instrument, horizon, target),
    FOREIGN KEY (feature_snapshot_id, instrument, cutoff) REFERENCES feature_snapshots (id, instrument, cutoff)
);
CREATE TABLE realised_outcomes (
    forecast_id bigint PRIMARY KEY REFERENCES forecasts,
    matured_at timestamptz NOT NULL,
    reconciled_at timestamptz NOT NULL CHECK (reconciled_at >= matured_at),
    realised_return numeric NOT NULL CHECK (realised_return > -1 AND realised_return < 'Infinity'::numeric)
);
CREATE TABLE job_executions (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_name text NOT NULL,
    execution_key text NOT NULL,
    state text NOT NULL CHECK (state IN ('QUEUED', 'RUNNING', 'COMPLETED', 'FAILED')),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (job_name, execution_key)
);
