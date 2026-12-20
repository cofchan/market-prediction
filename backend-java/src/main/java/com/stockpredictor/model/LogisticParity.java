package com.stockpredictor.model;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/** Offline parity check for a trusted local price-only logistic training export. */
public final class LogisticParity {
  private LogisticParity() {}

  public static void main(String[] args) throws Exception {
    if (args.length != 1)
      throw new IllegalArgumentException("Supply a trusted candidate directory");
    Path root = Path.of(args[0]);
    var mapper = new JsonMapper();
    var report = mapper.readTree(Files.readString(root.resolve("evaluation.json")));
    var bytes = Files.readAllBytes(root.resolve("model.onnx"));
    if (!HexFormat.of()
            .formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
            .equals(report.required("modelSha256").asString())
        || !mapper
            .valueToTree(
                List.of("return_1", "return_5", "close_to_sma_20", "realised_volatility_20"))
            .equals(report.required("features"))
        || !mapper.valueToTree(List.of(0, 1)).equals(report.required("classes"))) {
      throw new IllegalArgumentException("Incompatible candidate");
    }
    var env = OrtEnvironment.getEnvironment();
    var golden = report.required("golden");
    if (!golden.isArray() || golden.isEmpty())
      throw new IllegalArgumentException("Missing vectors");
    try (var options = new OrtSession.SessionOptions();
        var session = env.createSession(bytes, options)) {
      for (var vector : golden) {
        var features = mapper.treeToValue(vector.required("values"), float[].class);
        var expected = mapper.treeToValue(vector.required("probabilities"), double[].class);
        if (features.length != 4 || expected.length != 2)
          throw new IllegalArgumentException("Invalid vector shape");
        try (var tensor =
                OnnxTensor.createTensor(
                    env, java.nio.FloatBuffer.wrap(features), new long[] {1, 4});
            var result = session.run(Map.of("X", tensor))) {
          var actual = ((float[][]) result.get("probabilities").orElseThrow().getValue())[0];
          if (actual.length != 2) throw new IllegalArgumentException("Invalid class count");
          for (int i = 0; i < 2; i++) {
            if (!(Math.abs(actual[i] - expected[i]) <= 1e-5))
              throw new IllegalArgumentException("Probability mismatch");
          }
        }
      }
    }
    System.out.println("Java ONNX parity passed for " + golden.size() + " reference vectors");
  }
}
