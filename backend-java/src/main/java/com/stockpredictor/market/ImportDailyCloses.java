package com.stockpredictor.market;

import java.io.BufferedReader;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnNotWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnNotWebApplication
@ConditionalOnProperty("market.import")
class ImportDailyCloses implements ApplicationRunner {
  private static final Logger LOG = LoggerFactory.getLogger(ImportDailyCloses.class);
  private static final int MAX_ROWS = 20_000;
  private static final long MAX_BYTES = 4 * 1024 * 1024;
  private static final String HEADER = "symbol,source,observed_at,available_at,revision,close";

  private final MarketHistory history;

  ImportDailyCloses(MarketHistory history) {
    this.history = history;
  }

  @Override
  public void run(ApplicationArguments arguments) throws IOException {
    List<String> inputs = arguments.getOptionValues("market.import");
    if (inputs == null || inputs.size() != 1 || inputs.getFirst().isBlank()) {
      throw new IllegalArgumentException("Supply exactly one --market.import path");
    }
    List<MarketHistory.DailyClose> rows = read(Path.of(inputs.getFirst()), Instant.now());
    int inserted = history.importBatch(rows);
    LOG.atInfo()
        .addKeyValue("rows", rows.size())
        .addKeyValue("inserted", inserted)
        .log("Daily close import completed");
  }

  static List<MarketHistory.DailyClose> read(Path file, Instant now) throws IOException {
    if (!Files.isRegularFile(file) || Files.size(file) > MAX_BYTES) {
      throw new IllegalArgumentException("Expected a regular CSV file up to 4 MiB");
    }
    var rows = new ArrayList<MarketHistory.DailyClose>();
    try (BufferedReader input = Files.newBufferedReader(file)) {
      if (!HEADER.equals(input.readLine())) {
        throw new IllegalArgumentException("Invalid daily close CSV header");
      }
      String line;
      while ((line = input.readLine()) != null) {
        if (rows.size() == MAX_ROWS) {
          throw new IllegalArgumentException("Daily close CSV exceeds 20000 rows");
        }
        try {
          rows.add(parse(line, now));
        } catch (IllegalArgumentException | java.time.DateTimeException failure) {
          throw new IllegalArgumentException("Invalid daily close at line " + (rows.size() + 2));
        }
      }
    }
    return List.copyOf(rows);
  }

  private static MarketHistory.DailyClose parse(String line, Instant now) {
    String[] fields = line.split(",", -1);
    if (fields.length != 6
        || !(fields[0].equals("^GSPC") || fields[0].equals("^NDX"))
        || fields[1].equals(FredDailyCloses.SOURCE)
        || !fields[1].matches("[a-zA-Z0-9_-]{1,64}")
        || !fields[4].matches("[a-zA-Z0-9_.-]{1,64}")
        || !fields[5].matches("[0-9]{1,12}(\\.[0-9]{1,8})?")) {
      throw new IllegalArgumentException("Invalid daily close fields");
    }
    Instant observed = Instant.parse(fields[2]);
    Instant available = Instant.parse(fields[3]);
    BigDecimal close = new BigDecimal(fields[5]);
    if (observed.getNano() % 1000 != 0
        || available.getNano() % 1000 != 0
        || available.isBefore(observed)
        || available.isAfter(now)
        || close.signum() <= 0) {
      throw new IllegalArgumentException("Invalid daily close values");
    }
    return new MarketHistory.DailyClose(
        fields[0], fields[1], observed, available, fields[4], close);
  }
}
