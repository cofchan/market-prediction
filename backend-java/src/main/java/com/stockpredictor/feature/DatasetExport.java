package com.stockpredictor.feature;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
public class DatasetExport {
  private static final int MAX_ROWS = 5000;
  private final JdbcClient jdbc;
  private final JsonMapper json;

  DatasetExport(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  public String write(String symbol, String source, LocalDate from, LocalDate through, Path output)
      throws IOException {
    // Choose the first captured cutoff for each session, preserving its original provenance.
    List<Row> rows =
        jdbc.sql(
                """
        SELECT DISTINCT ON (session) input_provenance ->> 'session' AS session,
            id, cutoff, feature_values, input_provenance
        FROM feature_snapshots
        WHERE instrument = :symbol AND schema_version = :schema
            AND input_provenance ->> 'marketSource' = :source
            AND input_provenance ->> 'session' BETWEEN :first AND :last
        ORDER BY session, cutoff, id LIMIT :limit
        """)
            .param("symbol", symbol)
            .param("schema", DailyFeatures.VERSION)
            .param("source", source)
            .param("first", from.toString())
            .param("last", through.toString())
            .param("limit", MAX_ROWS + 1)
            .query(
                (row, index) ->
                    new Row(
                        row.getString("id"),
                        row.getString("session"),
                        row.getObject("cutoff", java.time.OffsetDateTime.class)
                            .toInstant()
                            .toString(),
                        json.readTree(row.getString("feature_values")),
                        json.readTree(row.getString("input_provenance"))))
            .list();
    if (rows.isEmpty() || rows.size() > MAX_ROWS) {
      throw new IllegalArgumentException("Export requires between 1 and 5000 captured sessions");
    }
    JsonNode schema =
        jdbc.sql("SELECT ordered_features FROM feature_schemas WHERE version = :version")
            .param("version", DailyFeatures.VERSION)
            .query((row, index) -> json.readTree(row.getString(1)))
            .single();
    var dataset =
        new Export("snapshot-dataset-v1", DailyFeatures.VERSION, symbol, source, schema, rows);
    byte[] bytes = json.writeValueAsBytes(dataset);
    String digest = sha256(bytes);
    Path target = output.toAbsolutePath().normalize();
    Path parent = target.getParent();
    if (parent == null) {
      throw new IllegalArgumentException("Export output must be a file");
    }
    Path temporary = Files.createTempFile(parent, ".dataset-", ".tmp");
    try {
      Files.write(temporary, bytes);
      jdbc.sql(
              """
          INSERT INTO dataset_versions (id, schema_version, snapshot_index_sha256, created_at)
          VALUES (:id, :schema, :digest, now()) ON CONFLICT (id) DO NOTHING
          """)
          .param("id", "snapshot-" + digest)
          .param("schema", DailyFeatures.VERSION)
          .param("digest", digest)
          .update();
      Files.move(temporary, target);
    } finally {
      Files.deleteIfExists(temporary);
    }
    return digest;
  }

  private static String sha256(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException failure) {
      throw new IllegalStateException("SHA-256 unavailable", failure);
    }
  }

  record Export(
      String format,
      String schemaVersion,
      String instrument,
      String marketSource,
      JsonNode features,
      List<Row> rows) {}

  record Row(String snapshotId, String session, String cutoff, JsonNode values, JsonNode inputs) {}
}
