"""Offline validation of versioned deployment bundles."""

import argparse
import hashlib
import json
import math
from datetime import datetime
from pathlib import Path
from typing import NoReturn, cast

from jsonschema import Draft202012Validator, FormatChecker, ValidationError
from referencing import Registry, Resource

MAX_METADATA_BYTES = 4 * 1024 * 1024
MAX_ARTIFACT_BYTES = 256 * 1024 * 1024
PROBABILITY_TOLERANCE = 1e-5


def reject_constant(value: str) -> NoReturn:
    raise ValueError(f"Non-finite JSON constant: {value}")


def unique_keys(items: list[tuple[str, object]]) -> dict[str, object]:
    result: dict[str, object] = {}
    for key, value in items:
        if key in result:
            raise ValueError(f"Duplicate JSON property: {key}")
        result[key] = value
    return result


def read_json(path: Path) -> tuple[dict[str, object], str]:
    with path.open("rb") as stream:
        data = stream.read(MAX_METADATA_BYTES + 1)
    if len(data) > MAX_METADATA_BYTES:
        raise ValueError(f"{path.name} exceeds the metadata size limit")
    value: object = json.loads(
        data, parse_constant=reject_constant, object_pairs_hook=unique_keys
    )
    if not isinstance(value, dict):
        raise ValueError(f"{path.name} must contain a JSON object")
    return cast(dict[str, object], value), hashlib.sha256(data).hexdigest()


def artifact_digest(path: Path) -> str:
    digest = hashlib.sha256()
    size = 0
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(65536), b""):
            size += len(block)
            if size > MAX_ARTIFACT_BYTES:
                raise ValueError("Artifact exceeds the size limit")
            digest.update(block)
    if size == 0:
        raise ValueError("Artifact is empty")
    return digest.hexdigest()


def validate_bundle(
    contracts: Path, manifest_path: Path, artifact: Path, golden_path: Path
) -> None:
    """Validate the bundle structure and byte digests without loading a native model."""
    feature_schema, _ = read_json(contracts / "feature-schema.v1.schema.json")
    manifest_schema, _ = read_json(contracts / "model-manifest.v1.schema.json")
    golden_schema, _ = read_json(contracts / "golden-vectors.v1.schema.json")
    registry = Registry().with_resource(
        str(feature_schema["$id"]), Resource.from_contents(feature_schema)
    )
    manifest, _ = read_json(manifest_path)
    golden, golden_digest = read_json(golden_path)
    Draft202012Validator(
        manifest_schema, registry=registry, format_checker=FormatChecker()
    ).validate(manifest)
    Draft202012Validator(golden_schema).validate(golden)
    if manifest["goldenSha256"] != golden_digest or manifest[
        "artifactSha256"
    ] != artifact_digest(artifact):
        raise ValueError("Bundle digest mismatch")

    cutoff = datetime.fromisoformat(str(manifest["trainingCutoff"]))
    created = datetime.fromisoformat(str(manifest["createdAt"]))
    if cutoff.utcoffset() is None or created.utcoffset() is None or cutoff > created:
        raise ValueError("Invalid training cutoff or creation timestamp")

    schema = cast(dict[str, object], manifest["featureSchema"])
    features = cast(list[dict[str, str]], schema["features"])
    if len({feature["name"] for feature in features}) != len(features):
        raise ValueError("Feature names must be unique")
    metrics = cast(dict[str, float], manifest["validationMetrics"])
    if not all(math.isfinite(value) for value in metrics.values()):
        raise ValueError("Non-finite validation metric")

    output = cast(dict[str, int], manifest["output"])
    vectors = cast(list[dict[str, object]], golden["vectors"])
    has_missing = False
    for vector in vectors:
        values = cast(list[float | None], vector["features"])
        raw = cast(list[float], vector["raw"])
        probability = cast(float, vector["probabilityUp"])
        if len(values) != len(features) or len(raw) != output["rawWidth"]:
            raise ValueError("Golden vector width differs from the manifest")
        for value in values:
            if value is None:
                has_missing = True
            elif not math.isfinite(value) or abs(value) > 3.4028234663852886e38:
                raise ValueError("Golden feature exceeds finite float32 range")
        if not all(math.isfinite(value) and 0 <= value <= 1 for value in raw):
            raise ValueError("Raw outputs must be finite probabilities")
        if len(raw) == 2 and not math.isclose(
            sum(raw), 1.0, abs_tol=PROBABILITY_TOLERANCE
        ):
            raise ValueError("Class probabilities must sum to one")
        if not math.isclose(
            probability,
            raw[output["positiveIndex"]],
            rel_tol=0,
            abs_tol=PROBABILITY_TOLERANCE,
        ):
            raise ValueError(
                "Final probability differs from the declared positive class"
            )
    if has_missing != (manifest["missingValuePolicy"] == "native-nan"):
        raise ValueError(
            "Golden vectors do not exercise the declared missing-value policy"
        )


def main() -> int:
    """Run an offline research command."""
    parser = argparse.ArgumentParser(prog="stock-training")
    commands = parser.add_subparsers(dest="command", required=True)
    validate = commands.add_parser(
        "validate-bundle", help="Check a version 1 deployment bundle"
    )
    for name in ("contracts", "manifest", "artifact", "golden"):
        validate.add_argument(f"--{name}", type=Path, required=True)
    snapshots = commands.add_parser(
        "validate-snapshots", help="Validate a Java feature dataset"
    )
    snapshots.add_argument("dataset", type=Path)
    snapshots.add_argument("--sha256", required=True)
    snapshots.add_argument("--contracts", type=Path, required=True)
    logistic = commands.add_parser(
        "train-logistic", help="Evaluate and export a research candidate"
    )
    logistic.add_argument("dataset", type=Path)
    logistic.add_argument("--contracts", required=True, type=Path)
    logistic.add_argument("--sha256", required=True)
    logistic.add_argument("--output", required=True, type=Path)
    options = parser.parse_args()
    try:
        if options.command in ("validate-snapshots", "train-logistic"):
            from stock_training.datasets.snapshots import read_snapshots

            dataset = read_snapshots(options.dataset, options.sha256, options.contracts)
            if options.command == "train-logistic":
                from stock_training.logistic import train

                train(dataset, options.output, options.contracts)
            print(f"{dataset.dataset_id} verified ({len(dataset.rows)} snapshots).")
            return 0
        validate_bundle(
            options.contracts, options.manifest, options.artifact, options.golden
        )
    except (OSError, ValueError, OverflowError, ValidationError) as error:
        parser.exit(1, f"Validation failed: {error}\n")
    print("Bundle structure and digests verified.")
    return 0
