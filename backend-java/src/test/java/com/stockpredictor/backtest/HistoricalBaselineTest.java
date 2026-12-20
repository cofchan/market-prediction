package com.stockpredictor.backtest;

import static org.junit.jupiter.api.Assertions.*;

import com.stockpredictor.market.ExchangeSessions;
import java.time.LocalDate;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

class HistoricalBaselineTest {
  @Test
  void firstMatureReturnEnablesOneScorableForecast() {
    var closes = new TreeMap<LocalDate, HistoricalBaseline.Close>();
    var date = LocalDate.of(2020, 1, 1);
    while (closes.size() < 43) {
      if (ExchangeSessions.isSession(date)) {
        closes.put(date, new HistoricalBaseline.Close(100, ExchangeSessions.close(date)));
      }
      date = date.plusDays(1);
    }
    assertEquals(new HistoricalBaseline.Result(1, 0, 0), HistoricalBaseline.evaluate(closes));
    var maturity = closes.keySet().stream().skip(21).findFirst().orElseThrow();
    closes.put(
        maturity,
        new HistoricalBaseline.Close(
            100, maturity.atTime(21, 30).atZone(ExchangeSessions.ZONE).toInstant()));
    assertThrows(IllegalArgumentException.class, () -> HistoricalBaseline.evaluate(closes));
  }
}
