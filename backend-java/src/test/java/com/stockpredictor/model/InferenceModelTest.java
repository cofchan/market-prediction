package com.stockpredictor.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class InferenceModelTest {
  @Test
  void validatesAndCopiesNativeOutputs() {
    var raw = new ArrayList<>(List.of(0.3, 0.7));
    var prediction = new InferenceModel.Prediction(raw, 0.7);
    raw.clear();
    assertThat(prediction.raw()).containsExactly(0.3, 0.7);
    assertThatThrownBy(() -> new InferenceModel.Prediction(List.of(Double.NaN), 0.7))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new InferenceModel.Prediction(List.of(0.7), 1.01))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
