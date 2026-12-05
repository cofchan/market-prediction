package com.stockpredictor.model;

import java.util.List;

/** Loaded model owned by a verified registry entry. Implementations must release native handles. */
public interface InferenceModel extends AutoCloseable {
  String modelId();

  String modelVersion();

  String featureSchemaVersion();

  List<Feature> orderedFeatures();

  /**
   * Inputs are aligned to orderedFeatures. Null entries are allowed only by the manifest policy.
   */
  Prediction predict(List<Float> values);

  @Override
  void close();

  record Feature(String name, String type, String unit) {}

  /** Raw native outputs in manifest order and the final positive-return probability. */
  record Prediction(List<Double> raw, double probabilityUp) {
    public Prediction {
      raw = List.copyOf(raw);
      if (raw.isEmpty()
          || raw.stream().anyMatch(value -> !Double.isFinite(value))
          || !Double.isFinite(probabilityUp)
          || probabilityUp < 0
          || probabilityUp > 1) {
        throw new IllegalArgumentException("Invalid inference output");
      }
    }
  }
}
