package com.stockpredictor.market;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class HistoryController {
  private final MarketHistory history;

  HistoryController(MarketHistory history) {
    this.history = history;
  }

  @Operation(operationId = "listMarketSources", summary = "List sources with stored closes")
  @GetMapping(value = "/api/v1/markets/{symbol}/sources", produces = "application/json")
  List<String> sources(@PathVariable String symbol) {
    requireSymbol(symbol);
    return history.sources(symbol);
  }

  @Operation(
      operationId = "listMarketHistory",
      summary = "List index price closes at an availability cutoff")
  @GetMapping(value = "/api/v1/markets/{symbol}/history", produces = "application/json")
  List<MarketHistory.DailyClose> list(
      @PathVariable String symbol,
      @RequestParam @Pattern(regexp = "[a-zA-Z0-9_-]{1,64}") String source,
      @RequestParam(required = false) Instant cutoff,
      @RequestParam(defaultValue = "252") @Min(1) @Max(5000) int limit) {
    requireSymbol(symbol);
    Instant now = Instant.now();
    if (cutoff != null && cutoff.isAfter(now)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cutoff must not be in the future");
    }
    return history.list(symbol, source, cutoff == null ? now : cutoff, limit);
  }

  private void requireSymbol(String symbol) {
    if (!history.supports(symbol)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown index symbol");
    }
  }
}
