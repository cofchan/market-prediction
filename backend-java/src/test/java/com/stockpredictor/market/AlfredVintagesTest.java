package com.stockpredictor.market;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class AlfredVintagesTest {
  @Test
  void waitsUntilTheFullVintageDateHasElapsedAndRejectsMalformedValues() {
    var json = new JsonMapper();
    var today = LocalDate.parse("2024-03-15");
    var released =
        json.readTree(
            """
        {"date":"2024-02-01","realtime_start":"2024-03-12","value":"310.32"}
        """);
    assertThat(AlfredVintages.parse(released, today).availableAt())
        .isEqualTo(Instant.parse("2024-03-13T04:00:00Z"));
    assertThat(
            AlfredVintages.parse(
                json.readTree(
                    """
        {"date":"2024-02-01","realtime_start":"1776-07-04","value":"310.32"}
        """),
                today))
        .isNull();
    assertThatThrownBy(
            () ->
                AlfredVintages.parse(
                    json.readTree(
                        """
        {"date":"2024-02-01","realtime_start":"2024-03-12","value":"Infinity"}
        """),
                    today))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
