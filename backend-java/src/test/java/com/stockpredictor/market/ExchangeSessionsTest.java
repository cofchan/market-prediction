package com.stockpredictor.market;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ExchangeSessionsTest {
  @Test
  void resolvesDstShortSessionsAndExtraordinaryClosures() {
    assertThat(ExchangeSessions.close(LocalDate.parse("2024-03-08")))
        .isEqualTo(Instant.parse("2024-03-08T21:00:00Z"));
    assertThat(ExchangeSessions.close(LocalDate.parse("2024-03-11")))
        .isEqualTo(Instant.parse("2024-03-11T20:00:00Z"));
    assertThat(ExchangeSessions.close(LocalDate.parse("2024-11-29")))
        .isEqualTo(Instant.parse("2024-11-29T18:00:00Z"));
    assertThat(ExchangeSessions.isSession(LocalDate.parse("2024-06-19"))).isFalse();
    assertThat(ExchangeSessions.isSession(LocalDate.parse("2025-01-09"))).isFalse();
    assertThat(ExchangeSessions.isSession(LocalDate.parse("2024-03-29"))).isFalse();
    assertThat(ExchangeSessions.isSession(LocalDate.parse("2021-12-31"))).isTrue();
    assertThat(ExchangeSessions.latestClosed(Instant.parse("2024-11-29T17:59:59Z")))
        .isEqualTo(LocalDate.parse("2024-11-27"));
  }
}
