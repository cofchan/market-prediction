"""Read an immutable Java feature snapshot export without database credentials."""

import hashlib
import json
import math
import re
from dataclasses import dataclass
from datetime import date, datetime
from pathlib import Path
from typing import cast

from jsonschema import Draft202012Validator, FormatChecker

MAX_DATASET_BYTES = 48 * 1024 * 1024
FEATURES = (
    ("return_1", "ratio"),
    ("return_5", "ratio"),
    ("close_to_sma_20", "ratio"),
    ("realised_volatility_20", "annualised_ratio"),
    ("vix", "index_points"),
    ("treasury_10y", "percent"),
    ("treasury_10y_minus_2y", "percentage_points"),
    ("cpi", "index_points"),
    ("unemployment", "percent"),
)


@dataclass(frozen=True)
class Snapshot:
    """Canonical feature vector in declared feature order."""

    snapshot_id: str
    session: date
    cutoff: datetime
    values: tuple[float | None, ...]
    close: float
    previous_session: date


@dataclass(frozen=True)
class SnapshotDataset:
    """A content-addressed set of time-ordered snapshots for one instrument."""

    dataset_id: str
    instrument: str
    market_source: str
    schema_version: str
    feature_names: tuple[str, ...]
    rows: tuple[Snapshot, ...]


def read_snapshots(
    path: Path, expected_sha256: str, contracts: Path
) -> SnapshotDataset:
    """Verify both the original bytes and the daily-v1 data contract before reading."""
    from stock_training.cli import read_json, reject_constant, unique_keys

    if not re.fullmatch(r"[0-9a-f]{64}", expected_sha256):
        raise ValueError("Expected a lowercase SHA-256 digest")
    with path.open("rb") as stream:
        raw = stream.read(MAX_DATASET_BYTES + 1)
    if (
        len(raw) > MAX_DATASET_BYTES
        or hashlib.sha256(raw).hexdigest() != expected_sha256
    ):
        raise ValueError("Snapshot dataset size or digest mismatch")

    document = json.loads(
        raw, parse_constant=reject_constant, object_pairs_hook=unique_keys
    )
    schema, _ = read_json(contracts / "snapshot-dataset.v1.schema.json")
    Draft202012Validator(schema, format_checker=FormatChecker()).validate(document)
    if document["features"] != [
        {"name": name, "type": "float32", "unit": unit} for name, unit in FEATURES
    ]:
        raise ValueError("Unexpected feature order, type or unit")

    snapshots: list[Snapshot] = []
    ids: set[str] = set()
    for row in document["rows"]:
        snapshot_id = str(row["snapshotId"])
        session = date.fromisoformat(row["session"])
        cutoff = datetime.fromisoformat(row["cutoff"])
        if snapshot_id in ids or (
            snapshots
            and (session <= snapshots[-1].session or cutoff <= snapshots[-1].cutoff)
        ):
            raise ValueError(
                "Snapshot identities and cutoffs must be unique and ordered"
            )
        _validate_inputs(row["inputs"], session, cutoff, document["marketSource"])
        values = cast(list[float | None], row["values"])
        for index, value in enumerate(values):
            if value is None:
                if index < 4:
                    raise ValueError("A required price feature is missing")
            else:
                _check_finite(value)
        prices = row["inputs"]["prices"]
        snapshots.append(
            Snapshot(
                snapshot_id,
                session,
                cutoff,
                tuple(values),
                float(prices[-1]["close"]),
                date.fromisoformat(prices[-2]["date"]),
            )
        )
        ids.add(snapshot_id)

    return SnapshotDataset(
        "snapshot-" + expected_sha256,
        document["instrument"],
        document["marketSource"],
        document["schemaVersion"],
        tuple(name for name, _ in FEATURES),
        tuple(snapshots),
    )


def _check_finite(value: float) -> None:
    if not math.isfinite(value) or abs(value) > 3.4028234663852886e38:
        raise ValueError("Snapshot value exceeds finite float32 range")


def _validate_inputs(
    inputs: dict[str, object], session: date, cutoff: datetime, source: str
) -> None:
    if inputs["marketSource"] != source or inputs["session"] != session.isoformat():
        raise ValueError("Snapshot provenance conflicts with dataset identity")
    prices = cast(list[dict[str, object]], inputs["prices"])
    days = [date.fromisoformat(str(price["date"])) for price in prices]
    if sorted(set(days)) != days or days[-1] != session:
        raise ValueError("Snapshot price inputs must be unique and ordered")
    for price in prices:
        observed = datetime.fromisoformat(str(price["observedAt"]))
        available = datetime.fromisoformat(str(price["availableAt"]))
        if not observed <= available <= cutoff:
            raise ValueError("Price input falls outside the snapshot cutoff")
    macro = cast(dict[str, dict[str, object]], inputs["macro"])
    for item in macro.values():
        observed_date = date.fromisoformat(str(item["date"]))
        vintage = date.fromisoformat(str(item["vintage"]))
        available = datetime.fromisoformat(str(item["availableAt"]))
        if observed_date > session or observed_date > vintage or available > cutoff:
            raise ValueError("Macro input falls outside the snapshot cutoff")
        if item["value"] is not None:
            _check_finite(cast(float, item["value"]))
