# Market Research usage menu

[Open the dashboard](http://127.0.0.1:8081) · [Start or stop the app](#start-or-stop-the-app) · [Refresh market history](#refresh-market-history) · [Troubleshooting](#troubleshooting)

## Dashboard menu

| View | How to use it | Current availability |
| --- | --- | --- |
| [Market overview](http://127.0.0.1:8081/) | Select **S&P 500** or **Nasdaq 100**, then choose a data source if more than one is listed. Hover over the chart to inspect a stored close. | Shows up to 252 daily price-index closes. The summary displays the latest stored value and its session date. |
| [Forecast](http://127.0.0.1:8081/forecast) | Select an index and a horizon of 21, 63, 126 or 252 trading sessions. | Forecasts await a validated model. |
| [Backtesting](http://127.0.0.1:8081/backtests) | Select the index and horizon you want to evaluate. | Benchmark comparisons await walk-forward evaluation. |
| [Risk](http://127.0.0.1:8081/risk) | Select the index and horizon you want to inspect. | Risk estimates await validated models. |
| [Data and models](http://127.0.0.1:8081/status) | Open the dedicated view for data and model status. | Shows freshness, last successful refresh and provider failures. |

The app is for research. Index closes are in index points. The horizon selector applies to forecast research and the history chart displays its own fixed observation window.

## Start or stop the app

Make sure Docker is running and the repository's git-ignored `.env` contains `MARKET_DB_PASSWORD`. Run from the repository root:

```sh
docker compose up --build --wait --wait-timeout 180
```

Open the [dashboard](http://127.0.0.1:8081). To stop the stack and keep the database volume, run `docker compose down`. For first-time setup, see the [README](../README.md#start-locally).

## Refresh market history

The Java backend downloads FRED closes at startup and on trading days at **9:30 p.m. New York time** by default. Reload the overview after the download completes. The latest session date can differ by index because each series has its own publication timing.

To trigger a new fetch now, run `docker compose restart backend`. The dashboard may briefly show a connection error while the backend restarts. To add a separate authorized CSV source, follow the [manual import instructions](../README.md#optional-historical-close-import).

## Troubleshooting

| Symptom | Check |
| --- | --- |
| Dashboard does not open | Run `docker compose ps` and check that all three services are healthy. |
| Market catalog is unavailable | Check [backend readiness](http://127.0.0.1:8080/ready) and run `docker compose logs --tail=100 backend`. |
| No historical closes appear | Check that `MARKET_FRED_ENABLED` is enabled for the Compose backend. Check the Data and models view, then reload the overview after a successful import. |
| The latest stored session looks old | Check the latest session shown by FRED for [S&P 500](https://fred.stlouisfed.org/series/SP500) or [Nasdaq 100](https://fred.stlouisfed.org/series/NASDAQ100). |
| Forecast, risk or backtesting has no results | Check the [implementation status](IMPLEMENTATION_STATUS.md) for what is currently available. |
