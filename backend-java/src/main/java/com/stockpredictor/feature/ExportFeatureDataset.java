package com.stockpredictor.feature;

import com.stockpredictor.market.ExchangeSessions;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnNotWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnNotWebApplication
@ConditionalOnProperty("feature.export")
class ExportFeatureDataset implements ApplicationRunner {
  private static final Logger LOG = LoggerFactory.getLogger(ExportFeatureDataset.class);
  private final FeatureSnapshots snapshots;
  private final DatasetExport export;

  ExportFeatureDataset(FeatureSnapshots snapshots, DatasetExport export) {
    this.snapshots = snapshots;
    this.export = export;
  }

  @Override
  public void run(ApplicationArguments arguments) throws java.io.IOException {
    String symbol = option(arguments, "feature.symbol");
    String source = option(arguments, "feature.source");
    LocalDate from = LocalDate.parse(option(arguments, "feature.from"));
    LocalDate through = LocalDate.parse(option(arguments, "feature.through"));
    Path output = Path.of(option(arguments, "feature.export"));
    if (!(symbol.equals("^GSPC") || symbol.equals("^NDX"))
        || !source.matches("[a-zA-Z0-9_-]{1,64}")
        || from.getYear() < 2000
        || through.isBefore(from)
        || through.isAfter(LocalDate.now(ExchangeSessions.ZONE))
        || ChronoUnit.DAYS.between(from, through) > 7500) {
      throw new IllegalArgumentException("Invalid instrument, source or export date range");
    }
    if (arguments.containsOption("feature.capture")) {
      Instant now = Instant.now();
      for (LocalDate day = from; !day.isAfter(through); day = day.plusDays(1)) {
        Instant cutoff =
            day.atTime(LocalTime.of(23, 59, 59)).atZone(ExchangeSessions.ZONE).toInstant();
        if (ExchangeSessions.isSession(day) && !cutoff.isAfter(now)) {
          snapshots.capture(symbol, source, cutoff);
        }
      }
    }
    String digest = export.write(symbol, source, from, through, output);
    LOG.atInfo()
        .addKeyValue("sha256", digest)
        .addKeyValue("dataset_id", "snapshot-" + digest)
        .log("Feature dataset exported");
  }

  private static String option(ApplicationArguments arguments, String name) {
    var values = arguments.getOptionValues(name);
    if (values == null || values.size() != 1 || values.getFirst().isBlank()) {
      throw new IllegalArgumentException("Supply exactly one --" + name);
    }
    return values.getFirst();
  }
}
