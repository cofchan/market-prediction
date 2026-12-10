"""Offline feature parity and snapshot reader checks using synthetic prices."""

import hashlib
import json
import math
import os
import statistics
from pathlib import Path
from typing import Any

import pytest

from stock_training.datasets.snapshots import FEATURES, read_snapshots

ROOT = Path(__file__).resolve().parents[2]


def fixture() -> dict[str, Any]:
    return dict(
        json.loads((ROOT / "fixtures/synthetic-daily-features.json").read_text())
    )


def test_reference_matches_shared_feature_fixture() -> None:
    synthetic = fixture()
    closes = synthetic["closes"][:21]
    returns = [b / a - 1 for a, b in zip(closes, closes[1:], strict=False)]
    features = (
        returns[-1],
        closes[-1] / closes[-6] - 1,
        closes[-1] / statistics.mean(closes[1:]) - 1,
        statistics.stdev(returns) * math.sqrt(252),
    )
    assert features == pytest.approx(synthetic["expectedPriceFeatures"], abs=1e-7)


def test_snapshot_reader_checks_identity_order_and_cutoff(tmp_path: Path) -> None:
    synthetic = fixture()
    sessions = synthetic["sessions"][:21]
    inputs = {
        "marketSource": "synthetic",
        "session": sessions[-1],
        "macro": {},
        "prices": [
            {
                "date": session,
                "close": close,
                "availableAt": f"{session}T22:00:00Z",
                "observedAt": f"{session}T21:00:00Z",
                "revision": "initial",
            }
            for session, close in zip(sessions, synthetic["closes"], strict=False)
        ],
    }
    row = {
        "snapshotId": "bd9dd1d6-6949-4b41-a357-b9b07da10e74",
        "session": sessions[-1],
        "cutoff": sessions[-1] + "T23:00:00Z",
        "values": synthetic["expectedPriceFeatures"] + [None] * 5,
        "inputs": inputs,
    }
    features = [
        {"name": name, "type": "float32", "unit": unit} for name, unit in FEATURES
    ]
    export = {
        "format": "snapshot-dataset-v1",
        "schemaVersion": "daily-v1",
        "marketSource": "synthetic",
        "instrument": "^GSPC",
        "features": features,
        "rows": [row],
    }
    output = tmp_path / "synthetic.json"

    def write() -> str:
        raw = json.dumps(export).encode()
        output.write_bytes(raw)
        return hashlib.sha256(raw).hexdigest()

    digest = write()
    dataset = read_snapshots(output, digest, ROOT / "contracts")
    assert dataset.dataset_id == "snapshot-" + digest
    assert dataset.rows[0].values[4:] == (None,) * 5
    with pytest.raises(ValueError, match="digest"):
        read_snapshots(output, "0" * 64, ROOT / "contracts")

    features.reverse()
    with pytest.raises(ValueError, match="feature order"):
        read_snapshots(output, write(), ROOT / "contracts")
    features.reverse()
    inputs["prices"][-1]["availableAt"] = "2024-02-01T12:00:00Z"
    with pytest.raises(ValueError, match="cutoff"):
        read_snapshots(output, write(), ROOT / "contracts")


def test_reads_java_captured_export() -> None:
    cross_language = os.environ.get("PHASE2_TEST_DATASET_DIR")
    if not cross_language:
        pytest.skip("Run the Java integration test with PHASE2_TEST_DATASET_DIR first")
    directory = Path(cross_language)
    dataset = read_snapshots(
        directory / "phase2-java.json",
        (directory / "phase2-java.sha256").read_text(),
        ROOT / "contracts",
    )
    assert len(dataset.rows) == 2
    assert dataset.rows[0].values[:4] == pytest.approx(
        fixture()["expectedPriceFeatures"], abs=1e-7
    )
    assert dataset.rows[0].values[4:7] == (None, None, None)
    assert dataset.rows[0].values[7] == pytest.approx(310.32, abs=1e-4)
    assert dataset.rows[1].values[7] == pytest.approx(311.32, abs=1e-4)
