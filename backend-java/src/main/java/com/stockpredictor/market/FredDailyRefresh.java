package com.stockpredictor.market;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(name = "market.fred.enabled", havingValue = "true")
class FredDailyRefresh {
  private static final Logger LOG = LoggerFactory.getLogger(FredDailyRefresh.class);
  private final FredDailyCloses provider;
  private final MarketHistory history;

  FredDailyRefresh(FredDailyCloses provider, MarketHistory history) {
    this.provider = provider;
    this.history = history;
  }

  @Scheduled(initialDelay = 1000)
  @Scheduled(cron = "${market.fred.cron:0 30 21 * * *}", zone = "America/New_York")
  void refresh() {
    refreshSeries("^GSPC", "SP500");
    if (!Thread.currentThread().isInterrupted()) {
      refreshSeries("^NDX", "NASDAQ100");
    }
  }

  private void refreshSeries(String symbol, String series) {
    try {
      var closes = provider.fetch(series);
      int inserted = history.recordFredCloses(symbol, closes, Instant.now());
      LOG.atInfo()
          .addKeyValue("symbol", symbol)
          .addKeyValue("inserted", inserted)
          .addKeyValue(
              "latest_session",
              closes.keySet().stream().max(java.time.LocalDate::compareTo).orElseThrow())
          .log("FRED close refresh completed");
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
    } catch (Exception exception) {
      LOG.atWarn()
          .addKeyValue("symbol", symbol)
          .addKeyValue("error_type", exception.getClass().getSimpleName())
          .log("FRED close refresh failed");
    }
  }
}
