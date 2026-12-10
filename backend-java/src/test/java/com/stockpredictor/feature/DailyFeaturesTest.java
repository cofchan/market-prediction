package com.stockpredictor.feature;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.stream.IntStream;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class DailyFeaturesTest {
  @Test
  void matchesTheSharedSyntheticReferenceAndRejectsOutliers() {
    var fixture =
        new JsonMapper().readTree(Path.of("../fixtures/synthetic-daily-features.json").toFile());
    double[] closes =
        IntStream.range(0, 21).mapToDouble(i -> fixture.path("closes").get(i).asDouble()).toArray();
    float[] actual = DailyFeatures.priceFeatures(closes);
    for (int i = 0; i < actual.length; i++) {
      assertThat((double) actual[i])
          .isCloseTo(fixture.path("expectedPriceFeatures").get(i).asDouble(), Offset.offset(1e-7));
    }
    closes[20] *= 2;
    assertThatThrownBy(() -> DailyFeatures.priceFeatures(closes))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Implausible");
  }
}
