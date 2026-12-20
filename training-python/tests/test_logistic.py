"""Synthetic data for the offline research export and Java parity check."""

import json
import math
import os
from datetime import UTC, date, datetime, time, timedelta
from pathlib import Path

import pytest

from stock_training.datasets.snapshots import FEATURES, Snapshot, SnapshotDataset
from stock_training.logistic import train


def test_purged_logistic_export(tmp_path: Path) -> None:
    sessions = []
    for i in range(220):
        day = date(2020, 1, 1) + timedelta(days=i)
        if day.weekday() < 5:
            sessions.append(day)
    rows = tuple(
        Snapshot(
            str(i),
            day,
            datetime.combine(day, time(22), UTC),
            (math.cos(i / 5), math.sin(i / 5), 0.0, 0.1, None, None, None, None, None),
            100 + math.sin(i / 5),
            sessions[i - 1] if i else day - timedelta(days=1),
        )
        for i, day in enumerate(sessions)
    )
    dataset = SnapshotDataset(
        "synthetic",
        "^GSPC",
        "synthetic-test",
        "daily-v1",
        tuple(name for name, _ in FEATURES),
        rows,
    )
    output = Path(os.environ.get("PHASE3_TEST_EXPORT_DIR", str(tmp_path))) / "candidate"
    train(dataset, output, Path(__file__).resolve().parents[2] / "contracts")
    report = json.loads((output / "evaluation.json").read_text())
    assert report["lastTrainingLabelCutoff"] < report["firstTestCutoff"]
    assert report["testCount"] > 0
    assert len(report["golden"]) == 8
    with pytest.raises(ValueError, match="already exists"):
        train(dataset, output, Path(__file__).resolve().parents[2] / "contracts")
