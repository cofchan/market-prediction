import hashlib
import json
from pathlib import Path
from typing import Any

import pytest
from jsonschema import ValidationError

from stock_training.cli import validate_bundle

CONTRACTS = Path(__file__).resolve().parents[2] / "contracts"


def write_json(path: Path, value: dict[str, Any]) -> str:
    data = json.dumps(value).encode()
    path.write_bytes(data)
    return hashlib.sha256(data).hexdigest()


@pytest.mark.parametrize("artifact_format", ["ONNX", "XGBOOST_JSON", "XGBOOST_UBJSON"])
def test_synthetic_bundle_contract(tmp_path: Path, artifact_format: str) -> None:
    # Synthetic byte/dimension fixture. No native inference or market performance.
    artifact = tmp_path / "synthetic.bin"
    artifact.write_bytes(b"synthetic contract test placeholder")
    onnx = artifact_format == "ONNX"
    golden = tmp_path / "golden.json"
    golden_sha = write_json(
        golden,
        {
            "contractVersion": 1,
            "vectors": [
                {
                    "features": [None],
                    "raw": [0.25, 0.75] if onnx else [0.75],
                    "probabilityUp": 0.75,
                }
            ],
        },
    )
    manifest_path = tmp_path / "manifest.json"
    manifest: dict[str, Any] = {
        "contractVersion": 1,
        "modelId": "synthetic",
        "modelVersion": "1",
        "instrument": "^GSPC",
        "horizon": 21,
        "target": "close[t+h]/close[t]-1>0",
        "trainingCutoff": "2000-01-01T00:00:00Z",
        "createdAt": "2000-01-02T00:00:00Z",
        "datasetId": "synthetic-test",
        "featureSchema": {
            "version": "synthetic-v1",
            "features": [
                {"name": "synthetic_input", "type": "float32", "unit": "ratio"}
            ],
        },
        "missingValuePolicy": "native-nan",
        "preprocessingVersion": "identity-v1",
        "calibrationVersion": "identity-v1",
        "artifactFormat": artifact_format,
        "artifactSha256": hashlib.sha256(artifact.read_bytes()).hexdigest(),
        "goldenSha256": golden_sha,
        "validationMetrics": {"synthetic_test_marker": 0},
        "libraryVersions": {"synthetic-test": "none"},
        "native": (
            {
                "opset": 17,
                "inputName": "x",
                "outputName": "p",
                "dtype": "float32",
                "inputRank": 2,
                "outputRank": 2,
            }
            if onnx
            else {"objective": "binary:logistic", "dtype": "float32"}
        ),
        "output": {
            "semantics": "probability-positive-return",
            "classOrder": [0, 1],
            "rawWidth": 2 if onnx else 1,
            "positiveIndex": 1 if onnx else 0,
        },
    }
    write_json(manifest_path, manifest)
    validate_bundle(CONTRACTS, manifest_path, artifact, golden)

    manifest["output"]["classOrder"] = [1, 0]
    write_json(manifest_path, manifest)
    with pytest.raises(ValidationError):
        validate_bundle(CONTRACTS, manifest_path, artifact, golden)

    manifest["output"]["classOrder"] = [0, 1]
    write_json(manifest_path, manifest)
    artifact.write_bytes(b"modified artifact")
    with pytest.raises(ValueError, match="digest mismatch"):
        validate_bundle(CONTRACTS, manifest_path, artifact, golden)
