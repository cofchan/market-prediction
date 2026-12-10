package com.stockpredictor.market;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Downloads exact index series from FRED's public graph CSV export. */
@Component
class FredDailyCloses implements MarketCloseProvider {
  static final String SOURCE = "fred";
  private static final int MAX_BYTES = 512 * 1024;

  @Override
  public Map<LocalDate, BigDecimal> fetch(String series) throws IOException, InterruptedException {
    if (!series.equals("SP500") && !series.equals("NASDAQ100")) {
      throw new IllegalArgumentException("Unsupported FRED series");
    }
    var uri =
        URI.create(
            "https://fred.stlouisfed.org/graph/fredgraph.csv?id=" + series + "&cosd=2000-01-01");
    return parse(FredHttp.get(uri, MAX_BYTES), series);
  }

  static Map<LocalDate, BigDecimal> completedSessions(
      Map<LocalDate, BigDecimal> observations, Instant retrieved) {
    LocalDate today = retrieved.atZone(ExchangeSessions.ZONE).toLocalDate();
    LocalDate completed = ExchangeSessions.latestClosed(retrieved);
    Map<LocalDate, BigDecimal> closes = new LinkedHashMap<>();
    observations.forEach(
        (date, price) -> {
          if (date.isAfter(today)) {
            throw new IllegalArgumentException("FRED supplied a future observation date");
          }
          // The graph feed has historically reported some non-session index values.
          if (!date.isAfter(completed) && ExchangeSessions.isSession(date)) {
            closes.put(date, price);
          }
        });
    if (closes.isEmpty()) {
      throw new IllegalArgumentException("FRED supplied no completed session closes");
    }
    return closes;
  }

  static Map<LocalDate, BigDecimal> parse(String csv, String series) {
    var lines = csv.lines().iterator();
    if (!lines.hasNext() || !lines.next().equals("observation_date," + series)) {
      throw new IllegalArgumentException("Unexpected FRED series header");
    }
    Map<LocalDate, BigDecimal> closes = new LinkedHashMap<>();
    LocalDate previous = null;
    while (lines.hasNext()) {
      String[] row = lines.next().split(",", -1);
      if (row.length != 2) {
        throw new IllegalArgumentException("Invalid FRED row width");
      }
      LocalDate date = LocalDate.parse(row[0]);
      if (previous != null && !date.isAfter(previous)) {
        throw new IllegalArgumentException("FRED dates must be strictly increasing");
      }
      previous = date;
      if (row[1].isEmpty() || row[1].equals(".")) {
        continue;
      }
      if (!row[1].matches("[0-9]{1,12}(\\.[0-9]{1,8})?")) {
        throw new IllegalArgumentException("Invalid FRED close");
      }
      var close = new BigDecimal(row[1]);
      if (close.signum() <= 0) {
        throw new IllegalArgumentException("FRED close must be positive");
      }
      closes.put(date, close);
    }
    if (closes.isEmpty()) {
      throw new IllegalArgumentException("FRED returned no closes");
    }
    return closes;
  }
}
