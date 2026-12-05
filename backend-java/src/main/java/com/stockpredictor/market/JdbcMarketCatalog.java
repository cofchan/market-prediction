package com.stockpredictor.market;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcMarketCatalog implements MarketCatalog {
  private final JdbcClient jdbc;

  JdbcMarketCatalog(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<Market> list() {
    return jdbc.sql("SELECT symbol, name, exchange_timezone FROM instruments ORDER BY symbol")
        .query((row, index) -> new Market(row.getString(1), row.getString(2), row.getString(3)))
        .list();
  }
}
