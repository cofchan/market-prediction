package com.stockpredictor.market;

public enum MacroSeries {
  VIXCLS(7),
  DGS10(7),
  DGS2(7),
  CPIAUCSL(75),
  UNRATE(75);

  private final int maxAgeDays;

  MacroSeries(int maxAgeDays) {
    this.maxAgeDays = maxAgeDays;
  }

  public int maxAgeDays() {
    return maxAgeDays;
  }
}
