package com.stockpredictor.market;

import io.swagger.v3.oas.annotations.Operation;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class DataStatusController {
  private final ProviderStatus status;

  DataStatusController(ProviderStatus status) {
    this.status = status;
  }

  @Operation(
      operationId = "listDataStatus",
      summary = "List online provider freshness and refresh state")
  @GetMapping(value = "/api/v1/data/status", produces = "application/json")
  List<ProviderStatus.Status> list() {
    return status.list(Instant.now());
  }
}
