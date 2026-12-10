package com.stockpredictor.market;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

interface MacroVintageProvider {
  boolean enabled();

  List<Vintage> fetch(MacroSeries series, Instant asOf) throws IOException, InterruptedException;

  record Vintage(
      LocalDate observationDate, LocalDate vintageDate, Instant availableAt, BigDecimal value) {}
}
