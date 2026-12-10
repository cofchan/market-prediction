package com.stockpredictor.market;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ProviderStatus {
  private final JdbcClient jdbc;
  private final boolean fredEnabled;
  private final MacroVintageProvider macro;

  ProviderStatus(
      JdbcClient jdbc,
      @Value("${market.fred.enabled}") boolean fredEnabled,
      MacroVintageProvider macro) {
    this.jdbc = jdbc;
    this.fredEnabled = fredEnabled;
    this.macro = macro;
  }

  void record(String provider, String series, Instant tried, LocalDate latest, String error) {
    var attempted = tried.atOffset(ZoneOffset.UTC);
    jdbc.sql(
            """
        INSERT INTO provider_refreshes (provider, series, attempted_at, last_success_at, latest_date, error_code)
        VALUES (:provider, :series, :attempt, :success, :latest, :error)
        ON CONFLICT (provider, series) DO UPDATE SET attempted_at = excluded.attempted_at,
            last_success_at = coalesce(excluded.last_success_at, provider_refreshes.last_success_at),
            latest_date = coalesce(excluded.latest_date, provider_refreshes.latest_date),
            error_code = excluded.error_code
        WHERE provider_refreshes.attempted_at <= excluded.attempted_at
        """)
        .param("provider", provider)
        .param("series", series)
        .param("attempt", attempted)
        .param("success", error == null ? attempted : null)
        .param("latest", latest)
        .param("error", error)
        .update();
  }

  List<Status> list(Instant now) {
    LocalDate closed = ExchangeSessions.latestClosed(now);
    var entries = new ArrayList<Status>();
    entries.add(read("fred", "SP500", fredEnabled, closed));
    entries.add(read("fred", "NASDAQ100", fredEnabled, closed));
    for (MacroSeries series : MacroSeries.values()) {
      entries.add(
          read("alfred", series.name(), macro.enabled(), closed.minusDays(series.maxAgeDays())));
    }
    return List.copyOf(entries);
  }

  private Status read(String provider, String series, boolean enabled, LocalDate freshFrom) {
    return jdbc.sql(
            """
        SELECT attempted_at, last_success_at, latest_date, error_code FROM provider_refreshes
        WHERE provider = :provider AND series = :series
        """)
        .param("provider", provider)
        .param("series", series)
        .query(
            (row, index) -> {
              var attempt = row.getObject("attempted_at", OffsetDateTime.class);
              var success = row.getObject("last_success_at", OffsetDateTime.class);
              var latest = row.getObject("latest_date", LocalDate.class);
              String error = row.getString("error_code");
              State state =
                  !enabled
                      ? State.DISABLED
                      : error != null
                          ? State.ERROR
                          : latest == null
                              ? State.UNAVAILABLE
                              : latest.isBefore(freshFrom) ? State.STALE : State.FRESH;
              return new Status(
                  provider,
                  series,
                  state,
                  attempt.toInstant(),
                  success == null ? null : success.toInstant(),
                  latest,
                  error);
            })
        .optional()
        .orElseGet(
            () ->
                new Status(
                    provider,
                    series,
                    enabled ? State.UNAVAILABLE : State.DISABLED,
                    null,
                    null,
                    null,
                    null));
  }

  enum State {
    DISABLED,
    UNAVAILABLE,
    STALE,
    FRESH,
    ERROR
  }

  @Schema(
      name = "ProviderStatus",
      requiredProperties = {"provider", "series", "state"})
  record Status(
      String provider,
      String series,
      State state,
      @Schema(nullable = true) Instant lastAttemptAt,
      @Schema(nullable = true) Instant lastSuccessAt,
      @Schema(nullable = true) LocalDate latestDate,
      @Schema(nullable = true) String errorCode) {}
}
