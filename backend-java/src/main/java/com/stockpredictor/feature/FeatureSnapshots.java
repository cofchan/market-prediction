package com.stockpredictor.feature;

import com.stockpredictor.market.ExchangeSessions;
import com.stockpredictor.market.MacroSeries;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
public class FeatureSnapshots {
  private final JdbcClient jdbc;
  private final JsonMapper json;

  FeatureSnapshots(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  /** Materialise one cutoff if its latest completed session has a contiguous price window. */
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public boolean capture(String symbol, String source, Instant requestedCutoff) {
    Instant cutoff = requestedCutoff.truncatedTo(ChronoUnit.MICROS);
    if (cutoff.isAfter(Instant.now())) {
      throw new IllegalArgumentException("Cutoff must not be in the future");
    }
    OffsetDateTime utc = cutoff.atOffset(ZoneOffset.UTC);
    String id =
        UUID.nameUUIDFromBytes(
                (DailyFeatures.VERSION + "|" + symbol + "|" + cutoff)
                    .getBytes(StandardCharsets.UTF_8))
            .toString();
    var existing =
        jdbc.sql(
                """
        SELECT input_provenance ->> 'marketSource' FROM feature_snapshots WHERE id = :id
        """)
            .param("id", id)
            .query(String.class)
            .optional();
    if (existing.isPresent()) {
      if (!existing.get().equals(source)) {
        throw new IllegalArgumentException(
            "Cutoff already captured from a different market source");
      }
      return true;
    }

    LocalDate session = ExchangeSessions.latestClosed(cutoff);
    LocalDate first = session;
    for (int i = 1; i < DailyFeatures.WINDOW; i++) {
      if (first.equals(LocalDate.of(2000, 1, 3))) {
        return false;
      }
      first = ExchangeSessions.previous(first);
    }
    var prices = prices(symbol, source, first, session, utc);
    var closeValues = new double[DailyFeatures.WINDOW];
    LocalDate expected = session;
    if (prices.size() != DailyFeatures.WINDOW) {
      return false;
    }
    for (int i = prices.size() - 1; i >= 0; i--) {
      Price price = prices.get(i);
      if (!price.date().equals(expected)) {
        return false;
      }
      closeValues[i] = price.close();
      if (i > 0) {
        expected = ExchangeSessions.previous(expected);
      }
    }
    var macro = new EnumMap<MacroSeries, MacroInput>(MacroSeries.class);
    for (MacroSeries series : MacroSeries.values()) {
      macroInput(series, session, utc).forEach(row -> macro.put(series, row));
    }
    Float[] features =
        DailyFeatures.vector(
            closeValues,
            value(macro, MacroSeries.VIXCLS),
            value(macro, MacroSeries.DGS10),
            value(macro, MacroSeries.DGS2),
            value(macro, MacroSeries.CPIAUCSL),
            value(macro, MacroSeries.UNRATE));
    // A spread must use a matched pair of observations from the same session date.
    if (features[6] != null
        && !macro.get(MacroSeries.DGS10).date().equals(macro.get(MacroSeries.DGS2).date())) {
      features[6] = null;
    }
    var provenance =
        Map.of(
            "marketSource",
            source,
            "session",
            session.toString(),
            "prices",
            new ArrayList<>(prices),
            "macro",
            macro);
    jdbc.sql(
            """
        INSERT INTO feature_snapshots (id, instrument, cutoff, schema_version, feature_values, input_provenance)
        VALUES (:id, :symbol, :cutoff, :schema, CAST(:features AS jsonb), CAST(:inputs AS jsonb))
        """)
        .param("id", id)
        .param("symbol", symbol)
        .param("cutoff", utc)
        .param("schema", DailyFeatures.VERSION)
        .param("features", json.writeValueAsString(features))
        .param("inputs", json.writeValueAsString(provenance))
        .update();
    return true;
  }

  private List<Price> prices(
      String symbol, String source, LocalDate first, LocalDate last, OffsetDateTime cutoff) {
    return jdbc.sql(
            """
        SELECT DISTINCT ON (session) (observed_at AT TIME ZONE 'America/New_York')::date AS session,
            observed_at, available_at, revision, close
        FROM market_observations
        WHERE instrument = :symbol AND source = :source AND observed_at >= :first
            AND observed_at < :end AND available_at <= :cutoff
        ORDER BY session, available_at DESC, observed_at DESC, ingested_at DESC, revision DESC
        """)
        .param("symbol", symbol)
        .param("source", source)
        .param("cutoff", cutoff)
        .param("first", first.atStartOfDay(ExchangeSessions.ZONE).toOffsetDateTime())
        .param("end", last.plusDays(1).atStartOfDay(ExchangeSessions.ZONE).toOffsetDateTime())
        .query(
            (row, index) ->
                new Price(
                    row.getObject("session", LocalDate.class),
                    row.getObject("observed_at", OffsetDateTime.class).toInstant().toString(),
                    row.getObject("available_at", OffsetDateTime.class).toInstant().toString(),
                    row.getString("revision"),
                    row.getDouble("close")))
        .list();
  }

  private List<MacroInput> macroInput(
      MacroSeries series, LocalDate session, OffsetDateTime cutoff) {
    return jdbc.sql(
            """
        SELECT observation_date, vintage, available_at, value::double precision AS value FROM macro_vintages
        WHERE source = 'alfred' AND series = :series AND observation_date BETWEEN :first AND :session
            AND available_at <= :cutoff
        ORDER BY observation_date DESC, available_at DESC, vintage DESC LIMIT 1
        """)
        .param("series", series.name())
        .param("first", session.minusDays(series.maxAgeDays()))
        .param("session", session)
        .param("cutoff", cutoff)
        .query(
            (row, index) ->
                new MacroInput(
                    row.getObject("observation_date", LocalDate.class),
                    row.getString("vintage"),
                    row.getObject("available_at", OffsetDateTime.class).toInstant().toString(),
                    row.getObject("value", Double.class)))
        .list();
  }

  private static Double value(Map<MacroSeries, MacroInput> values, MacroSeries series) {
    var input = values.get(series);
    return input == null ? null : input.value();
  }

  record Price(
      LocalDate date, String observedAt, String availableAt, String revision, double close) {}

  record MacroInput(LocalDate date, String vintage, String availableAt, Double value) {}
}
