package com.stockpredictor.market;

import com.stockpredictor.feature.FeatureSnapshots;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class FredDailyRefresh {
  private static final Logger LOG = LoggerFactory.getLogger(FredDailyRefresh.class);
  private static final Map<String, String> INDEX_SERIES =
      Map.of("^GSPC", "SP500", "^NDX", "NASDAQ100");
  private final boolean marketEnabled;
  private final MarketCloseProvider provider;
  private final MarketHistory history;
  private final MacroVintageProvider macro;
  private final MacroHistory macroHistory;
  private final ProviderStatus status;
  private final FeatureSnapshots snapshots;
  private final JdbcTemplate jdbc;

  FredDailyRefresh(
      @Value("${market.fred.enabled}") boolean marketEnabled,
      MarketCloseProvider provider,
      MarketHistory history,
      MacroVintageProvider macro,
      MacroHistory macroHistory,
      ProviderStatus status,
      FeatureSnapshots snapshots,
      JdbcTemplate jdbc) {
    this.marketEnabled = marketEnabled;
    this.provider = provider;
    this.history = history;
    this.macro = macro;
    this.macroHistory = macroHistory;
    this.status = status;
    this.snapshots = snapshots;
    this.jdbc = jdbc;
  }

  @Scheduled(initialDelay = 1000)
  void startup() {
    runWithLock();
  }

  @Scheduled(cron = "${market.fred.cron:0 30 21 * * *}", zone = "America/New_York")
  void daily() {
    LocalDate today = Instant.now().atZone(ExchangeSessions.ZONE).toLocalDate();
    if (ExchangeSessions.isSession(today)
        && !ExchangeSessions.close(today).isAfter(Instant.now())) {
      runWithLock();
    }
  }

  private void runWithLock() {
    if (!marketEnabled && !macro.enabled()) {
      return;
    }
    jdbc.execute(
        (ConnectionCallback<Void>)
            connection -> {
              try (var statement = connection.createStatement()) {
                try (var result =
                    statement.executeQuery("SELECT pg_try_advisory_lock(238011, 2)")) {
                  if (!result.next() || !result.getBoolean(1)) {
                    return null;
                  }
                }
                try {
                  refresh();
                } finally {
                  statement.execute("SELECT pg_advisory_unlock(238011, 2)");
                }
              }
              return null;
            });
  }

  private void refresh() {
    var refreshed = new java.util.ArrayList<String>();
    if (marketEnabled) {
      INDEX_SERIES.forEach(
          (symbol, series) -> {
            if (runSeries(
                "fred",
                series,
                () -> {
                  var observations = provider.fetch(series);
                  Instant retrieved = Instant.now();
                  var closes = FredDailyCloses.completedSessions(observations, retrieved);
                  history.recordFredCloses(symbol, closes, retrieved);
                  return closes.keySet().stream().max(LocalDate::compareTo).orElseThrow();
                })) {
              refreshed.add(symbol);
            }
          });
    }
    if (macro.enabled()) {
      for (MacroSeries series : MacroSeries.values()) {
        runSeries(
            "alfred",
            series.name(),
            () -> {
              var vintages = macro.fetch(series, Instant.now());
              return macroHistory.record(series, vintages, Instant.now());
            });
      }
    }
    if (!Thread.currentThread().isInterrupted()) {
      Instant cutoff = Instant.now();
      for (String symbol : refreshed) {
        try {
          if (!snapshots.capture(symbol, FredDailyCloses.SOURCE, cutoff)) {
            LOG.atInfo()
                .addKeyValue("symbol", symbol)
                .log("Daily feature snapshot awaits a complete close window");
          }
        } catch (RuntimeException failure) {
          LOG.atWarn()
              .addKeyValue("symbol", symbol)
              .addKeyValue("error_type", failure.getClass().getSimpleName())
              .log("Daily feature snapshot failed");
        }
      }
    }
  }

  private boolean runSeries(String providerName, String series, Fetch fetch) {
    if (Thread.currentThread().isInterrupted()) {
      return false;
    }
    Instant attempt = Instant.now();
    try {
      LocalDate latest = fetch.run();
      status.record(providerName, series, attempt, latest, null);
      return true;
    } catch (InterruptedException failure) {
      Thread.currentThread().interrupt();
      return false;
    } catch (IOException | RuntimeException failure) {
      String error = failure instanceof IOException ? "TRANSPORT_ERROR" : "REFRESH_FAILED";
      status.record(providerName, series, attempt, null, error);
      LOG.atWarn()
          .addKeyValue("series", series)
          .addKeyValue("error_type", failure.getClass().getSimpleName())
          .log("Provider refresh failed");
      return false;
    }
  }

  @FunctionalInterface
  private interface Fetch {
    LocalDate run() throws IOException, InterruptedException;
  }
}
