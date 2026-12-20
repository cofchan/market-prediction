"""Cross-check the Java benchmark against a synthetic Python reference."""

import csv
import math
import subprocess
from datetime import UTC, date, datetime, time, timedelta
from pathlib import Path


def test_java_walk_forward_reference(tmp_path: Path) -> None:
    # Synthetic February/March 2024 sessions, excluding US exchange holidays.
    day = date(2024, 2, 1)
    sessions: list[date] = []
    while len(sessions) < 52:
        if day.weekday() < 5 and day not in {date(2024, 2, 19), date(2024, 3, 29)}:
            sessions.append(day)
        day += timedelta(days=1)
    prices = [100 + ((i * 7) % 19) for i in range(len(sessions))]
    csv_path = tmp_path / "synthetic.csv"
    with csv_path.open("w", newline="") as stream:
        writer = csv.writer(stream)
        writer.writerow(["session", "close", "available_at"])
        for session, price in zip(sessions, prices, strict=True):
            available = datetime.combine(session, time(22), UTC)
            writer.writerow([session, price, available.isoformat()])

    returns = [prices[i + 21] / prices[i] - 1 for i in range(len(prices) - 21)]
    brier = []
    mae = []
    for i in range(21, len(returns)):
        past = returns[: i - 20]
        probability = sum(r > 0 for r in past) / len(past)
        brier.append((probability - (returns[i] > 0)) ** 2)
        mae.append(abs(sum(past) / len(past) - returns[i]))
    root = Path(__file__).resolve().parents[2]
    java = root / "backend-java/src/main/java/com/stockpredictor"
    subprocess.run(
        [
            "javac",
            "-d",
            str(tmp_path),
            str(java / "market/ExchangeSessions.java"),
            str(java / "backtest/HistoricalBaseline.java"),
        ],
        check=True,
    )
    result = subprocess.check_output(
        [
            "java",
            "-cp",
            str(tmp_path),
            "com.stockpredictor.backtest.HistoricalBaseline",
            str(csv_path),
        ],
        text=True,
    )
    fields = dict(item.split("=") for item in result.strip()[7:-1].split(", "))
    assert int(fields["evaluated"]) == len(brier)
    assert math.isclose(float(fields["brier"]), sum(brier) / len(brier))
    assert math.isclose(float(fields["mae"]), sum(mae) / len(mae))
