package com.stockpredictor.market;

import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MarketController {
  private final MarketCatalog catalog;

  MarketController(MarketCatalog catalog) {
    this.catalog = catalog;
  }

  @GetMapping(value = "/api/v1/markets", produces = "application/json")
  @Operation(operationId = "listMarkets", summary = "List supported index metadata")
  List<Market> markets() {
    return catalog.list();
  }
}
