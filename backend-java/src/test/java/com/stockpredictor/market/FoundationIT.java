package com.stockpredictor.market;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.stockpredictor.feature.DatasetExport;
import com.stockpredictor.feature.FeatureSnapshots;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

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
  @Autowired MacroHistory macro;
  @Autowired FeatureSnapshots snapshots;
  @Autowired DatasetExport export;
  @Autowired ProviderStatus providers;
  @Autowired JsonMapper json;

  @Test
  void migratesAndServesTheFoundationEndpoints() throws Exception {
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE success", Integer.class))
        .isEqualTo(3);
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

  @Test
  void keepsLastSuccessWhenAProviderFailsAndReportsMissingOrStaleData() throws Exception {
    Instant now = Instant.now();
    assertThat(providers.list(now)).hasSize(7);
    LocalDate last = LocalDate.parse("2024-01-31");
    providers.record("fred", "SP500", now.minusSeconds(600), last, null);
    providers.record("fred", "SP500", now.minusSeconds(5), null, "TRANSPORT_ERROR");
    var enabled =
        new ProviderStatus(
            org.springframework.jdbc.core.simple.JdbcClient.create(jdbc),
            true,
            new AlfredVintages("", json));
    assertThat(enabled.list(now).getFirst().state()).isEqualTo(ProviderStatus.State.ERROR);
    assertThat(enabled.list(now).getFirst().lastSuccessAt()).isNotNull();
    providers.record("fred", "SP500", now, last, null);
    assertThat(enabled.list(now).getFirst().state()).isEqualTo(ProviderStatus.State.STALE);
    assertThat(enabled.list(now).get(1).state()).isEqualTo(ProviderStatus.State.UNAVAILABLE);
    mvc.perform(get("/api/v1/data/status"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].state").value("DISABLED"))
        .andExpect(jsonPath("$[0].latestDate").value("2024-01-31"));
  }

  @Test
  @org.springframework.transaction.annotation.Transactional
  void exportsSyntheticHistoryForLogisticTraining(@TempDir Path directory) throws Exception {
    var source = "synthetic-logistic";
    var start = LocalDate.of(2016, 1, 1);
    var day = start;
    var closes = new ArrayList<MarketHistory.DailyClose>();
    while (closes.size() < 185) {
      if (ExchangeSessions.isSession(day)) {
        var closed = ExchangeSessions.close(day);
        var price =
            BigDecimal.valueOf(100 + Math.sin(closes.size() / 5.0))
                .setScale(6, java.math.RoundingMode.HALF_UP);
        closes.add(
            new MarketHistory.DailyClose(
                "^GSPC", source, closed, closed.plusSeconds(60), "initial", price));
      }
      day = day.plusDays(1);
    }
    history.importBatch(closes);
    for (var close : closes.subList(20, closes.size())) {
      assertThat(snapshots.capture("^GSPC", source, close.availableAt())).isTrue();
    }
    var output = directory.resolve("phase3-java.json");
    var digest = export.write("^GSPC", source, start, day, output);
    var shared = System.getenv("PHASE2_TEST_DATASET_DIR");
    if (shared != null) {
      Files.copy(output, Path.of(shared, "phase3-java.json"));
      Files.writeString(Path.of(shared, "phase3-java.sha256"), digest);
    }
  }

  @Test
  void capturesPointInTimeFeaturesAndExportsRepeatableBytes(@TempDir Path directory)
      throws Exception {
    var fixture = json.readTree(Path.of("../fixtures/synthetic-daily-features.json").toFile());
    String source = "synthetic-feature-test";
    var closes = new ArrayList<MarketHistory.DailyClose>();
    for (int index = 0; index < fixture.path("closes").size(); index++) {
      LocalDate session = LocalDate.parse(fixture.path("sessions").get(index).asString());
      Instant closed = ExchangeSessions.close(session);
      closes.add(
          new MarketHistory.DailyClose(
              "^GSPC",
              source,
              closed,
              closed.plusSeconds(1800),
              "initial",
              fixture.path("closes").get(index).decimalValue()));
    }
    var first = Instant.parse("2024-01-31T23:00:00Z");
    var next = Instant.parse("2024-02-01T23:00:00Z");
    assertThat(history.importBatch(closes.subList(1, closes.size()))).isEqualTo(22);
    assertThat(snapshots.capture("^GSPC", source, first)).isFalse();
    history.importBatch(closes.subList(0, 1));

    var original =
        AlfredVintages.parse(
            json.readTree(
                """
        {"date":"2023-12-01","realtime_start":"2024-01-11","value":"310.32"}
        """),
            LocalDate.parse("2024-02-02"));
    var revised =
        AlfredVintages.parse(
            json.readTree(
                """
        {"date":"2023-12-01","realtime_start":"2024-01-31","value":"311.32"}
        """),
            LocalDate.parse("2024-02-02"));
    macro.record(MacroSeries.CPIAUCSL, List.of(original, revised), next);
    macro.record(MacroSeries.CPIAUCSL, List.of(original, revised), next);
    var conflict =
        new MacroVintageProvider.Vintage(
            original.observationDate(),
            original.vintageDate(),
            original.availableAt(),
            BigDecimal.ONE);
    assertThatThrownBy(() -> macro.record(MacroSeries.CPIAUCSL, List.of(conflict), next))
        .isInstanceOf(DataIntegrityViolationException.class);

    assertThat(snapshots.capture("^GSPC", source, first)).isTrue();
    assertThat(snapshots.capture("^GSPC", source, next)).isTrue();
    var last = closes.get(20);
    history.importBatch(
        List.of(
            new MarketHistory.DailyClose(
                last.symbol(),
                last.source(),
                last.observedAt(),
                first.plusSeconds(1),
                "late",
                last.close().add(BigDecimal.ONE))));
    assertThat(snapshots.capture("^GSPC", source, first)).isTrue();

    var output = directory.resolve("dataset.json");
    LocalDate from = LocalDate.parse("2024-01-31");
    LocalDate through = LocalDate.parse("2024-02-01");
    String digest = export.write("^GSPC", source, from, through, output);
    var second = directory.resolve("repeat.json");
    assertThat(export.write("^GSPC", source, from, through, second)).isEqualTo(digest);
    assertThat(Files.readAllBytes(output)).isEqualTo(Files.readAllBytes(second));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM dataset_versions WHERE id = ?",
                Integer.class,
                "snapshot-" + digest))
        .isEqualTo(1);
    var rows = json.readTree(output.toFile()).path("rows");
    assertThat(rows.size()).isEqualTo(2);
    assertThat(rows.get(0).path("values").get(4).isNull()).isTrue();
    assertThat(rows.get(0).path("values").get(7).asDouble())
        .isCloseTo(310.32, org.assertj.core.data.Offset.offset(1e-4));
    assertThat(rows.get(1).path("values").get(7).asDouble())
        .isCloseTo(311.32, org.assertj.core.data.Offset.offset(1e-4));
    assertThat(rows.get(0).path("inputs").path("prices").get(20).path("revision").asString())
        .isEqualTo("initial");
    assertThat(rows.get(0).path("cutoff").asString())
        .isEqualTo(first.atOffset(ZoneOffset.UTC).toInstant().toString());
    String crossLanguageDirectory = System.getenv("PHASE2_TEST_DATASET_DIR");
    if (crossLanguageDirectory != null) {
      Files.copy(output, Path.of(crossLanguageDirectory, "phase2-java.json"));
      Files.writeString(Path.of(crossLanguageDirectory, "phase2-java.sha256"), digest);
    }
  }
}
