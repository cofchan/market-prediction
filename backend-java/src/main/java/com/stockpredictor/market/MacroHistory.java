package com.stockpredictor.market;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class MacroHistory {
  private final JdbcTemplate jdbc;

  MacroHistory(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional
  public LocalDate record(
      MacroSeries series, List<MacroVintageProvider.Vintage> rows, Instant now) {
    var eligible = rows.stream().filter(row -> !row.availableAt().isAfter(now)).toList();
    jdbc.batchUpdate(
        """
        INSERT INTO macro_vintages (source, series, observation_date, vintage, available_at, value)
        VALUES ('alfred', ?, ?, ?, ?, ?)
        ON CONFLICT (source, series, observation_date, vintage) DO UPDATE
        SET available_at = CASE WHEN macro_vintages.available_at = excluded.available_at
              AND macro_vintages.value IS NOT DISTINCT FROM excluded.value
            THEN macro_vintages.available_at ELSE NULL END
        WHERE macro_vintages.available_at <> excluded.available_at
           OR macro_vintages.value IS DISTINCT FROM excluded.value
        """,
        eligible,
        500,
        (statement, row) -> {
          statement.setString(1, series.name());
          statement.setObject(2, row.observationDate());
          statement.setString(3, row.vintageDate().toString());
          statement.setObject(4, row.availableAt().atOffset(ZoneOffset.UTC));
          statement.setBigDecimal(5, row.value());
        });
    return jdbc.queryForObject(
        """
        SELECT max(observation_date) FROM (
          SELECT DISTINCT ON (observation_date) observation_date, value
          FROM macro_vintages WHERE source = 'alfred' AND series = ? AND available_at <= ?
          ORDER BY observation_date, available_at DESC, vintage DESC
        ) latest WHERE value IS NOT NULL
        """,
        (row, index) -> row.getObject(1, LocalDate.class),
        series.name(),
        OffsetDateTime.ofInstant(now, ZoneOffset.UTC));
  }
}
