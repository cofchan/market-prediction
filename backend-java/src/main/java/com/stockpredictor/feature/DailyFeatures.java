package com.stockpredictor.feature;

import java.util.stream.IntStream;

final class DailyFeatures {
  static final int WINDOW = 21;
  static final String VERSION = "daily-v1";

  private DailyFeatures() {}

  static float[] priceFeatures(double[] closes) {
    if (closes.length != WINDOW) {
      throw new IllegalArgumentException("Expected 21 consecutive session closes");
    }
    double total = 0;
    double sumSquares = 0;
    double sumCloses = 0;
    for (int index = 1; index < WINDOW; index++) {
      double change = closes[index] / closes[index - 1] - 1;
      if (!Double.isFinite(change) || Math.abs(change) > 0.5) {
        throw new IllegalArgumentException("Implausible close change");
      }
      total += change;
      sumSquares += change * change;
      sumCloses += closes[index];
    }
    double variance = Math.max(0, (sumSquares - total * total / 20) / 19);
    return new float[] {
      (float) (closes[20] / closes[19] - 1),
      (float) (closes[20] / closes[15] - 1),
      (float) (closes[20] / (sumCloses / 20) - 1),
      (float) Math.sqrt(252 * variance)
    };
  }

  static Float[] vector(
      double[] prices,
      Double vix,
      Double tenYear,
      Double twoYear,
      Double cpi,
      Double unemployment) {
    float[] computed = priceFeatures(prices);
    var features = new Float[9];
    IntStream.range(0, computed.length).forEach(index -> features[index] = computed[index]);
    features[4] = narrow(vix);
    features[5] = narrow(tenYear);
    features[6] = tenYear == null || twoYear == null ? null : narrow(tenYear - twoYear);
    features[7] = narrow(cpi);
    features[8] = narrow(unemployment);
    return features;
  }

  private static Float narrow(Double value) {
    return value == null ? null : value.floatValue();
  }
}
