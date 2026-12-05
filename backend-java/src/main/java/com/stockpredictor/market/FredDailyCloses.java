package com.stockpredictor.market;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

/** Downloads exact index series from FRED's public graph CSV export. */
@Component
class FredDailyCloses {
  static final String SOURCE = "fred";
  private static final int MAX_BYTES = 512 * 1024;

  Map<LocalDate, BigDecimal> fetch(String series) throws IOException, InterruptedException {
    if (!series.equals("SP500") && !series.equals("NASDAQ100")) {
      throw new IllegalArgumentException("Unsupported FRED series");
    }
    IOException failure = null;
    for (int attempt = 0; attempt < 3; attempt++) {
      try {
        return parse(download(series), series);
      } catch (IOException exception) {
        failure = exception;
        if (attempt < 2) {
          Thread.sleep(ThreadLocalRandom.current().nextLong(250, 750) * (attempt + 1));
        }
      }
    }
    throw new IOException("FRED download failed", failure);
  }

  private static String download(String series) throws IOException {
    var uri =
        URI.create(
            "https://fred.stlouisfed.org/graph/fredgraph.csv?id=" + series + "&cosd=2000-01-01");
    var connection = (HttpURLConnection) uri.toURL().openConnection();
    connection.setConnectTimeout(5000);
    connection.setReadTimeout(10000);
    connection.setInstanceFollowRedirects(false);
    try {
      int status = connection.getResponseCode();
      if (status == 429 || status >= 500) {
        throw new IOException("FRED returned HTTP " + status);
      }
      if (status != 200) {
        throw new IllegalArgumentException("FRED returned HTTP " + status);
      }
      try (var body = connection.getInputStream()) {
        byte[] bytes = body.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) {
          throw new IllegalArgumentException("FRED payload exceeds the size limit");
        }
        return new String(bytes, StandardCharsets.UTF_8);
      }
    } finally {
      connection.disconnect();
    }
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
