"""Price-only S&P 500 logistic research candidate for a 21-session return."""

import hashlib
import json
from datetime import UTC, datetime
from importlib.metadata import version
from pathlib import Path
from tempfile import TemporaryDirectory

import numpy as np
from skl2onnx import to_onnx
from sklearn.linear_model import LogisticRegression
from sklearn.pipeline import Pipeline, make_pipeline
from sklearn.preprocessing import StandardScaler

from stock_training.cli import validate_bundle
from stock_training.datasets.snapshots import FEATURES, Snapshot, SnapshotDataset

type Sample = tuple[Snapshot, Snapshot, float]


def _evaluate(
    training: list[Sample], test: list[Sample]
) -> tuple[
    Pipeline,
    np.typing.NDArray[np.float32],
    np.typing.NDArray[np.float64],
    dict[str, object],
]:
    cutoff = test[0][0].cutoff
    past = [s for s in training if s[1].cutoff < cutoff]
    y = np.array([r > 0 for _, _, r in past], dtype=np.int64)
    if len(set(y)) != 2:
        raise ValueError("Mature training labels must contain both classes")
    x = np.asarray([s.values[:4] for s, _, _ in past], dtype=np.float32)
    xt = np.asarray([s.values[:4] for s, _, _ in test], dtype=np.float32)
    yt = np.array([r > 0 for _, _, r in test])
    model = make_pipeline(StandardScaler(), LogisticRegression(random_state=0))
    model.fit(x, y)
    probabilities = model.predict_proba(xt)
    return (
        model,
        xt,
        probabilities,
        {
            "trainingCount": len(past),
            "testCount": len(test),
            "lastTrainingLabelCutoff": max(s[1].cutoff for s in past).isoformat(),
            "firstTestCutoff": cutoff.isoformat(),
            "lastTestCutoff": test[-1][0].cutoff.isoformat(),
            "modelBrier": float(np.mean((probabilities[:, 1] - yt) ** 2)),
            "frequencyBrier": float(np.mean((y.mean() - yt) ** 2)),
        },
    )


def train(dataset: SnapshotDataset, output: Path, contracts: Path) -> None:
    """Fit on mature labels and evaluate once on a final chronological block."""
    if dataset.instrument != "^GSPC":
        raise ValueError("Expected S&P 500 snapshots")
    rows = dataset.rows
    samples: list[tuple[Snapshot, Snapshot, float]] = []
    for i in range(len(rows) - 21):
        window = rows[i : i + 22]
        if all(
            b.previous_session == a.session
            for a, b in zip(window[:-1], window[1:], strict=True)
        ):
            samples.append(
                (window[0], window[-1], window[-1].close / window[0].close - 1)
            )
    split = 4 * len(samples) // 5
    test = samples[split:]
    if not test:
        raise ValueError("No eligible 21-session evaluation labels")
    development = [s for s in samples[:split] if s[1].cutoff < test[0][0].cutoff]
    folds = []
    for first, last in ((2, 3), (3, 4)):
        start, stop = len(development) * first // 4, len(development) * last // 4
        if start >= stop:
            raise ValueError("Insufficient data for walk-forward evaluation")
        _, _, _, metrics = _evaluate(development[:start], development[start:stop])
        folds.append(metrics)
    model, xt, probabilities, metrics = _evaluate(development, test)
    graph = to_onnx(
        model, xt[:1], target_opset=17, options={id(model[-1]): {"zipmap": False}}
    )
    artifact = graph.SerializeToString()
    report = {
        "datasetId": dataset.dataset_id,
        "source": dataset.market_source,
        "instrument": dataset.instrument,
        "horizon": 21,
        "features": dataset.feature_names[:4],
        "classes": [0, 1],
        **metrics,
        "walkForward": folds,
        "modelSha256": hashlib.sha256(artifact).hexdigest(),
        "golden": [
            {"values": a.tolist(), "probabilities": b.tolist()}
            for a, b in zip(xt[:8], probabilities[:8], strict=True)
        ],
    }
    if output.exists():
        raise ValueError("Output directory already exists")
    with TemporaryDirectory(dir=output.parent) as tmp:
        staged = Path(tmp) / "candidate"
        staged.mkdir()
        (staged / "model.onnx").write_bytes(artifact)
        (staged / "evaluation.json").write_text(json.dumps(report, indent=2))
        golden = {
            "contractVersion": 1,
            "vectors": [
                {
                    "features": a.tolist(),
                    "raw": b.tolist(),
                    "probabilityUp": float(b[1]),
                }
                for a, b in zip(xt[:8], probabilities[:8], strict=True)
            ],
        }
        golden_bytes = json.dumps(golden).encode()
        (staged / "golden.json").write_bytes(golden_bytes)
        manifest = {
            "contractVersion": 1,
            "modelId": "gspc-21-logistic",
            "modelVersion": report["modelSha256"],
            "target": "close[t+h]/close[t]-1>0",
            "instrument": dataset.instrument,
            "horizon": 21,
            "datasetId": dataset.dataset_id,
            "trainingCutoff": metrics["lastTrainingLabelCutoff"],
            "createdAt": datetime.now(UTC).isoformat(),
            "featureSchema": {
                "version": "daily-v1-prices",
                "features": [
                    {"name": n, "type": "float32", "unit": u} for n, u in FEATURES[:4]
                ],
            },
            "missingValuePolicy": "reject",
            "preprocessingVersion": "graph-v1",
            "calibrationVersion": "identity-v1",
            "artifactFormat": "ONNX",
            "artifactSha256": report["modelSha256"],
            "goldenSha256": hashlib.sha256(golden_bytes).hexdigest(),
            "validationMetrics": {
                "holdoutBrier": metrics["modelBrier"],
                "frequencyBrier": metrics["frequencyBrier"],
            },
            "libraryVersions": {
                k: version(k) for k in ("scikit-learn", "numpy", "skl2onnx", "onnx")
            },
            "native": {
                "opset": next(x.version for x in graph.opset_import if x.domain == ""),
                "inputName": graph.graph.input[0].name,
                "outputName": graph.graph.output[1].name,
                "dtype": "float32",
                "inputRank": 2,
                "outputRank": 2,
            },
            "output": {
                "semantics": "probability-positive-return",
                "classOrder": [0, 1],
                "rawWidth": 2,
                "positiveIndex": 1,
            },
        }
        (staged / "manifest.json").write_text(json.dumps(manifest, indent=2))
        validate_bundle(
            contracts,
            staged / "manifest.json",
            staged / "model.onnx",
            staged / "golden.json",
        )
        staged.rename(output)
