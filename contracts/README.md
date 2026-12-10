# Version 1 contracts

The market API snapshot generates Vue types. The Compose smoke test compares the live Springdoc response schema with that snapshot.

Model bundles carry the model manifest, native artifact and Python golden-vector JSON. Feature values follow the listed order and map to float32. ONNX consumes a single row shaped [1, feature count] and yields probabilities shaped [1, 2] for classes 0 and 1. XGBoost binary:logistic yields one positive-class probability. For native missing values use JSON null and map it to float32 NaN in Java. For the reject policy reject any missing feature before inference. Graph transformations run once inside ONNX, so the raw probability refers to the native graph output. External imputation, calibration, scaling, quantile ordering and ensembling require separate supported contract versions.

Golden pairs record native outputs and the final probability. Start parity at absolute tolerance 1e-5 per probability, with zero relative tolerance. Offline validation covers bundle metadata and digests. Registry approval must additionally verify trusted provenance, operator/opset support, native interface, bounded execution and Java/Python parity before loading a model for serving. SHA-256 checks bytes against the manifest. Approval needs an independently trusted manifest.

The contract tests generate synthetic payloads and placeholder bytes to exercise structure and tampering. No model performance or market observations come from these fixtures.


`snapshot-dataset.v1.schema.json` defines the JSON export for the canonical Java
`daily-v1` feature snapshots. The digest covers the full export, including the
ordered feature schema, session cutoffs and input provenance. The Python
`validate-snapshots` command additionally checks feature order, uniqueness and
point-in-time input eligibility.
