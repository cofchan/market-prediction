package com.stockpredictor.model;

import java.io.IOException;
import java.nio.file.Path;

/** Native adapter boundary. Only the registry may supply an approved, digest-checked artifact. */
public interface InferenceProvider {
  enum ArtifactFormat {
    ONNX,
    XGBOOST_JSON,
    XGBOOST_UBJSON
  }

  boolean supports(ArtifactFormat format);

  /** Interpret the manifest, validate the native interface and return an owned native session. */
  InferenceModel open(ArtifactFormat format, Path artifact, Path manifest) throws IOException;
}
