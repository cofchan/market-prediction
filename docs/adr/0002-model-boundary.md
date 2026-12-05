# ADR 0002 — Versioned model bundles and Java inference

Accepted. Use manifest-selected ONNX Runtime Java and XGBoost4J providers behind a shared Java interface. ONNX carries supported graph operations. XGBoost uses native JSON or UBJSON. Any external transformations require an explicit supported version. The initial contract records training identity, ordered features, output semantics, runtime version, validation evidence and the checksum of both artifact and golden fixture bytes.

For activation, an operator-approved registry must verify provenance, file bounds and digests before native loading, then compare Python golden outputs before atomically publishing the version. Keep the previous verified model for audited rollback. The initial bundle profile is for a positive-return probability. Return ranges and path events require new validated contracts. Phase 1 establishes interfaces and offline validation. Adapter implementation and runtime parity are gated in Phases 3 and 4.
