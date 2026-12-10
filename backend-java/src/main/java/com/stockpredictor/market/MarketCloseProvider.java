package com.stockpredictor.market;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

interface MarketCloseProvider {
  Map<LocalDate, BigDecimal> fetch(String series) throws IOException, InterruptedException;
}
