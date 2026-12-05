package com.stockpredictor.market;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
class FoundationIT {
  private static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:17.12");

  @DynamicPropertySource
  static void configureDatabase(DynamicPropertyRegistry properties) {
    DATABASE.start();
    properties.add("spring.datasource.url", DATABASE::getJdbcUrl);
    properties.add("spring.datasource.username", DATABASE::getUsername);
    properties.add("spring.datasource.password", DATABASE::getPassword);
  }

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired MarketHistory history;

  @Test
  void migratesAndServesTheFoundationEndpoints() throws Exception {
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE success", Integer.class))
        .isEqualTo(2);
    mvc.perform(get("/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"));
    mvc.perform(get("/ready"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"));
    mvc.perform(get("/api/v1/markets"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].symbol").value("^GSPC"))
        .andExpect(jsonPath("$[1].symbol").value("^NDX"));
    mvc.perform(get("/v3/api-docs"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.paths['/api/v1/markets'].get.operationId").value("listMarkets"));
  }

  @Test
  void rejectsObservationAvailabilityBeforeObservationTime() {
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
            INSERT INTO market_observations (instrument, source, observed_at, available_at, revision, close)
            VALUES ('^GSPC', 'synthetic-test', '2000-01-04Z', '2000-01-03Z', '0', 1)
            """))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void importsIdempotentlyAndServesPointInTimeHistory() throws Exception {
    var fixture = Path.of(getClass().getResource("/market/synthetic-closes.csv").toURI());
    var cutoff = Instant.parse("2000-01-05T23:00:00Z");
    var rows = ImportDailyCloses.read(fixture, Instant.parse("2000-01-07T00:00:00Z"));
    assertThat(history.importBatch(rows)).isEqualTo(3);
    assertThat(history.importBatch(rows)).isZero();

    var withConflict = new ArrayList<MarketHistory.DailyClose>();
    var row = rows.getFirst();
    withConflict.add(
        new MarketHistory.DailyClose(
            row.symbol(),
            row.source(),
            row.observedAt(),
            row.availableAt(),
            "rollback-test",
            row.close()));
    withConflict.add(
        new MarketHistory.DailyClose(
            row.symbol(),
            row.source(),
            row.observedAt(),
            row.availableAt(),
            row.revision(),
            row.close().add(java.math.BigDecimal.ONE)));
    assertThatThrownBy(() -> history.importBatch(withConflict))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM market_observations WHERE source = 'synthetic-test'",
                Integer.class))
        .isEqualTo(3);

    mvc.perform(get(URI.create("/api/v1/markets/%5EGSPC/sources")))
        .andExpect(status().isOk())
        .andExpect(content().json("[\"synthetic-test\"]"));
    mvc.perform(get(URI.create("/api/v1/markets/%5ENDX/sources")))
        .andExpect(status().isOk())
        .andExpect(content().json("[]"));

    var url = URI.create("/api/v1/markets/%5EGSPC/history");
    mvc.perform(get(url).param("source", "synthetic-test").param("cutoff", cutoff.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].revision").value("first"))
        .andExpect(jsonPath("$[0].close").value(100.5))
        .andExpect(jsonPath("$[1].close").value(110));
    mvc.perform(get(url).param("source", "synthetic-test"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].revision").value("correction"));
    mvc.perform(get(url).param("source", "another-source"))
        .andExpect(status().isOk())
        .andExpect(content().json("[]"));
    mvc.perform(get(url).param("source", "synthetic-test").param("limit", "0"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void fredReplaysReuseFirstAvailabilityAndCorrectionsStayHistorical() {
    var date = java.time.LocalDate.parse("2000-01-04");
    var first = Instant.parse("2000-01-05T02:00:00Z");
    var second = Instant.parse("2000-01-06T02:00:00Z");
    var values = java.util.Map.of(date, new java.math.BigDecimal("100.5"));
    assertThat(history.recordFredCloses("^NDX", values, first)).isEqualTo(1);
    assertThat(history.recordFredCloses("^NDX", values, second)).isZero();
    assertThat(
            history.recordFredCloses(
                "^NDX", java.util.Map.of(date, new java.math.BigDecimal("100.6")), second))
        .isEqualTo(1);
    assertThat(history.list("^NDX", "fred", first.minusSeconds(1), 10)).isEmpty();
    assertThat(history.list("^NDX", "fred", first, 10).getFirst().availableAt()).isEqualTo(first);
    assertThat(history.list("^NDX", "fred", second, 10).getFirst().close())
        .isEqualByComparingTo("100.6");
    jdbc.update("DELETE FROM market_observations WHERE instrument = '^NDX' AND source = 'fred'");
  }
}
