package com.stockpredictor.market;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
final class AlfredVintages implements MacroVintageProvider {
  static final String SOURCE = "alfred";
  private static final int PAGE_SIZE = 5000;
  private static final int MAX_ROWS = 100_000;
  private final String apiKey;
  private final JsonMapper json;

  AlfredVintages(@Value("${market.alfred.api-key}") String apiKey, JsonMapper json) {
    if (!apiKey.isEmpty() && !apiKey.matches("[a-z0-9]{32}")) {
      throw new IllegalArgumentException("Invalid FRED API key format");
    }
    this.apiKey = apiKey;
    this.json = json;
  }

  @Override
  public boolean enabled() {
    return !apiKey.isEmpty();
  }

  @Override
  public List<Vintage> fetch(MacroSeries series, Instant asOf)
      throws IOException, InterruptedException {
    var vintages = new ArrayList<Vintage>();
    int offset = 0;
    int count;
    LocalDate today = asOf.atZone(ExchangeSessions.ZONE).toLocalDate();
    do {
      var uri =
          URI.create(
              "https://api.stlouisfed.org/fred/series/observations?series_id="
                  + series.name()
                  + "&api_key="
                  + apiKey
                  + "&file_type=json&observation_start=2000-01-01"
                  + "&realtime_start=1776-07-04&realtime_end="
                  + today
                  + "&output_type=1&limit="
                  + PAGE_SIZE
                  + "&offset="
                  + offset);
      JsonNode page = json.readTree(FredHttp.get(uri, 2 * 1024 * 1024));
      count = page.path("count").asInt(-1);
      JsonNode rows = page.path("observations");
      if (count <= 0
          || count > MAX_ROWS
          || page.path("offset").asInt(-1) != offset
          || !rows.isArray()
          || rows.size() != Math.min(PAGE_SIZE, count - offset)) {
        throw new IllegalArgumentException("Invalid ALFRED page");
      }
      for (JsonNode row : rows) {
        Vintage vintage = parse(row, today);
        if (vintage != null) {
          vintages.add(vintage);
        }
      }
      offset += rows.size();
    } while (offset < count);
    if (vintages.stream().noneMatch(row -> row.value() != null)) {
      throw new IllegalArgumentException("ALFRED returned no dated values");
    }
    return List.copyOf(vintages);
  }

  static Vintage parse(JsonNode row, LocalDate today) {
    LocalDate observed = LocalDate.parse(row.path("date").asString());
    LocalDate vintage = LocalDate.parse(row.path("realtime_start").asString());
    if (observed.isAfter(today) || vintage.isAfter(today)) {
      throw new IllegalArgumentException("Future ALFRED date");
    }
    // An archive-wide sentinel or an apparent prerelease cannot establish availability.
    if (vintage.isBefore(observed)) {
      return null;
    }
    String value = row.path("value").asString();
    if (!value.equals(".") && !value.matches("-?[0-9]{1,12}(\\.[0-9]{1,8})?")) {
      throw new IllegalArgumentException("Invalid ALFRED value");
    }
    // ALFRED supplies dates only. Delay eligibility until the entire vintage day has elapsed.
    Instant available = vintage.plusDays(1).atStartOfDay(ExchangeSessions.ZONE).toInstant();
    return new Vintage(
        observed, vintage, available, value.equals(".") ? null : new BigDecimal(value));
  }
}
