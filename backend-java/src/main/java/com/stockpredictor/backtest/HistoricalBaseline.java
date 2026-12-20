package com.stockpredictor.backtest;

import com.stockpredictor.market.ExchangeSessions;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.PriorityQueue;
import java.util.TreeMap;

/** Offline S&P 500 benchmark on one source of first-published, availability-dated closes. */
public final class HistoricalBaseline {
  private HistoricalBaseline() {}

  record Close(double value, Instant available) {}

  record Label(double value, Instant available) {}

  record Result(int evaluated, double brier, double mae) {}

  static Result evaluate(TreeMap<LocalDate, Close> closes) {
    var pending = new PriorityQueue<Label>(Comparator.comparing(Label::available));
    int mature = 0;
    int up = 0;
    int evaluated = 0;
    double sum = 0;
    double squaredError = 0;
    double absoluteError = 0;
    for (var entry : closes.entrySet()) {
      var session = entry.getKey();
      var cutoff = session.atTime(21, 30).atZone(ExchangeSessions.ZONE).toInstant();
      if (entry.getValue().available().isAfter(cutoff)) {
        continue;
      }
      while (!pending.isEmpty() && pending.element().available().isBefore(cutoff)) {
        double outcome = pending.remove().value();
        up += outcome > 0 ? 1 : 0;
        sum += outcome;
        mature++;
      }
      var target = session;
      for (int sessions = 0; sessions < 21; ) {
        target = target.plusDays(1);
        if (target.getYear() > 2099) {
          break;
        }
        if (ExchangeSessions.isSession(target)) {
          sessions++;
        }
      }
      var end = closes.get(target);
      if (end == null) {
        continue;
      }
      double outcome = end.value() / entry.getValue().value() - 1;
      if (mature > 0) {
        double error = (double) up / mature - (outcome > 0 ? 1 : 0);
        squaredError += error * error;
        absoluteError += Math.abs(sum / mature - outcome);
        evaluated++;
      }
      pending.add(new Label(outcome, end.available()));
    }
    if (evaluated == 0) {
      throw new IllegalArgumentException("Insufficient point-in-time coverage to score a forecast");
    }
    return new Result(evaluated, squaredError / evaluated, absoluteError / evaluated);
  }

  /** Input CSV contains a single source, one first-published close per S&P 500 session. */
  public static void main(String[] args) throws IOException {
    if (args.length != 1) {
      throw new IllegalArgumentException("Supply one S&P 500 first-publication CSV path");
    }
    var closes = new TreeMap<LocalDate, Close>();
    try (var reader = Files.newBufferedReader(Path.of(args[0]))) {
      if (!"session,close,available_at".equals(reader.readLine())) {
        throw new IllegalArgumentException("Expected session,close,available_at");
      }
      String line;
      while ((line = reader.readLine()) != null) {
        var fields = line.split(",", -1);
        if (fields.length != 3) {
          throw new IllegalArgumentException("Expected three fields");
        }
        var date = LocalDate.parse(fields[0]);
        var value = new BigDecimal(fields[1]).doubleValue();
        var available = Instant.parse(fields[2]);
        if (!(value >= 0.000001 && value <= 1e12)
            || available.isBefore(ExchangeSessions.close(date))
            || closes.putIfAbsent(date, new Close(value, available)) != null) {
          throw new IllegalArgumentException("Invalid or duplicate close for " + date);
        }
      }
    }
    System.out.println(evaluate(closes));
  }
}
