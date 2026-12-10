CREATE TABLE provider_refreshes (
    provider text NOT NULL,
    series text NOT NULL,
    attempted_at timestamptz NOT NULL,
    last_success_at timestamptz,
    latest_date date,
    error_code text,
    PRIMARY KEY (provider, series)
);

ALTER TABLE feature_snapshots ADD COLUMN input_provenance jsonb;
ALTER TABLE feature_snapshots ADD CONSTRAINT feature_input_object
    CHECK (jsonb_typeof(input_provenance) = 'object');

CREATE INDEX macro_point_in_time ON macro_vintages (source, series, observation_date DESC, available_at DESC);
CREATE INDEX market_session_lookup ON market_observations (instrument, source, observed_at DESC, available_at DESC);

INSERT INTO feature_schemas (version, ordered_features) VALUES ('daily-v1', '[
    {"name":"return_1","type":"float32","unit":"ratio"},
    {"name":"return_5","type":"float32","unit":"ratio"},
    {"name":"close_to_sma_20","type":"float32","unit":"ratio"},
    {"name":"realised_volatility_20","type":"float32","unit":"annualised_ratio"},
    {"name":"vix","type":"float32","unit":"index_points"},
    {"name":"treasury_10y","type":"float32","unit":"percent"},
    {"name":"treasury_10y_minus_2y","type":"float32","unit":"percentage_points"},
    {"name":"cpi","type":"float32","unit":"index_points"},
    {"name":"unemployment","type":"float32","unit":"percent"}
]');
