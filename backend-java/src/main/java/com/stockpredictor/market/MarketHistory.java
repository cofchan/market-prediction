package com.stockpredictor.market;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class MarketHistory {
  private final JdbcClient jdbc;

  MarketHistory(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  boolean supports(String symbol) {
    return jdbc.sql("SELECT EXISTS (SELECT 1 FROM instruments WHERE symbol = :symbol)")
        .param("symbol", symbol)
        .query(Boolean.class)
        .single();
  }

  @Transactional
  public int recordFredCloses(
      String symbol, Map<LocalDate, BigDecimal> closes, Instant retrievedAt) {
    ZoneId exchange =
        ZoneId.of(
            jdbc.sql("SELECT exchange_timezone FROM instruments WHERE symbol = :symbol FOR UPDATE")
                .param("symbol", symbol)
                .query(String.class)
                .single());
    Map<Instant, BigDecimal> latest = new HashMap<>();
    jdbc.sql(
            """
        SELECT DISTINCT ON (observed_at) observed_at, close
        FROM market_observations
        WHERE instrument = :symbol AND source = :source
        ORDER BY observed_at, available_at DESC, ingested_at DESC, revision DESC
        """)
        .param("symbol", symbol)
        .param("source", FredDailyCloses.SOURCE)
        .query(
            row -> {
              latest.put(
                  row.getObject("observed_at", OffsetDateTime.class).toInstant(),
                  row.getBigDecimal("close"));
            });
    LocalDate today = retrievedAt.atZone(exchange).toLocalDate();
    Instant available = retrievedAt.truncatedTo(ChronoUnit.MICROS);
    String revision = UUID.randomUUID().toString();
    var updates = new ArrayList<DailyClose>();
    closes.forEach(
        (date, price) -> {
          if (date.isAfter(today)) {
            throw new IllegalArgumentException("FRED supplied a future observation date");
          }
          // The feed supplies a session date, represented by exchange-local midnight.
          Instant observation = date.atStartOfDay(exchange).toInstant();
          BigDecimal previous = latest.get(observation);
          if (previous == null || previous.compareTo(price) != 0) {
            updates.add(
                new DailyClose(
                    symbol, FredDailyCloses.SOURCE, observation, available, revision, price));
          }
        });
    return importBatch(updates);
  }

  @Transactional
  public int importBatch(List<DailyClose> observations) {
    int inserted = 0;
    for (DailyClose close : observations) {
      int changed =
          identity(
                  """
          INSERT INTO market_observations (instrument, source, observed_at, revision, available_at, close)
          VALUES (:symbol, :source, :observed, :revision, :available, :close)
          ON CONFLICT (instrument, source, observed_at, revision) DO NOTHING
          """,
                  close)
              .param("available", close.availableAt().atOffset(ZoneOffset.UTC))
              .param("close", close.close())
              .update();
      if (changed == 0) {
        boolean matches =
            identity(
                    """
            SELECT available_at = :available AND close = :close
            FROM market_observations
            WHERE instrument = :symbol AND source = :source
              AND observed_at = :observed AND revision = :revision
            """,
                    close)
                .param("available", close.availableAt().atOffset(ZoneOffset.UTC))
                .param("close", close.close())
                .query(Boolean.class)
                .single();
        if (!matches) {
          throw new IllegalArgumentException("Conflicting observation revision");
        }
      }
      inserted += changed;
    }
    return inserted;
  }

  List<String> sources(String symbol) {
    return jdbc.sql(
            "SELECT DISTINCT source FROM market_observations WHERE instrument = :symbol ORDER BY source")
        .param("symbol", symbol)
        .query(String.class)
        .list();
  }

  @Transactional(readOnly = true)
  public List<DailyClose> list(String symbol, String source, Instant cutoff, int limit) {
    return jdbc.sql(
            """
        SELECT * FROM (
            SELECT DISTINCT ON (observed_at)
                instrument, source, observed_at, available_at, revision, close
            FROM market_observations
            WHERE instrument = :symbol AND source = :source AND available_at <= :cutoff
            ORDER BY observed_at DESC, available_at DESC, ingested_at DESC, revision DESC
            LIMIT :limit
        ) history ORDER BY observed_at
        """)
        .param("symbol", symbol)
        .param("source", source)
        .param("cutoff", cutoff.atOffset(ZoneOffset.UTC))
        .param("limit", limit)
        .query(
            (row, index) ->
                new DailyClose(
                    row.getString("instrument"),
                    row.getString("source"),
                    row.getObject("observed_at", OffsetDateTime.class).toInstant(),
                    row.getObject("available_at", OffsetDateTime.class).toInstant(),
                    row.getString("revision"),
                    row.getBigDecimal("close")))
        .list();
  }

  private JdbcClient.StatementSpec identity(String sql, DailyClose close) {
    return jdbc.sql(sql)
        .param("symbol", close.symbol())
        .param("source", close.source())
        .param("observed", close.observedAt().atOffset(ZoneOffset.UTC))
        .param("revision", close.revision());
  }

  record DailyClose(
      String symbol,
      String source,
      Instant observedAt,
      Instant availableAt,
      String revision,
      BigDecimal close) {}
}
