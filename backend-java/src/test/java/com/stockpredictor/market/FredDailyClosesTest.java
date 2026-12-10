package com.stockpredictor.market;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FredDailyClosesTest {
  @Test
  void readsExactSeriesAndSkipsMissingCloses() {
    var closes =
        FredDailyCloses.parse(
            """
            observation_date,SP500
            2000-01-03,1500.12
            2000-01-04,
            2000-01-05,.
            2000-01-06,1520.01
            """,
            "SP500");
    assertThat(closes)
        .containsEntry(LocalDate.parse("2000-01-03"), new BigDecimal("1500.12"))
        .hasSize(2);
  }

  @Test
  void rejectsMislabeledSeriesAndDuplicateDates() {
    assertThatThrownBy(() -> FredDailyCloses.parse("observation_date,NASDAQ100\n", "SP500"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                FredDailyCloses.parse(
                    "observation_date,SP500\n2000-01-03,1500\n2000-01-03,1501\n", "SP500"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void ignoresNonSessionValuesAndIncompleteSessionsWithoutLosingValidCloses() {
    LocalDate thursday = LocalDate.parse("2019-04-18");
    LocalDate goodFriday = LocalDate.parse("2019-04-19");
    LocalDate monday = LocalDate.parse("2019-04-22");
    Instant retrieved = Instant.parse("2019-04-22T19:59:59Z");
    var observations =
        Map.of(thursday, BigDecimal.TEN, goodFriday, BigDecimal.ONE, monday, BigDecimal.TWO);
    assertThat(FredDailyCloses.completedSessions(observations, retrieved))
        .containsExactlyEntriesOf(Map.of(thursday, BigDecimal.TEN));
    assertThatThrownBy(
            () ->
                FredDailyCloses.completedSessions(
                    Map.of(monday.plusDays(1), BigDecimal.ONE), retrieved))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("future");
  }
}
