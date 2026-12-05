package com.stockpredictor.market;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MarketController.class)
class MarketControllerTest {
  @Autowired MockMvc mvc;
  @MockitoBean MarketCatalog catalog;

  @Test
  void servesTypedMetadataAndRequestId() throws Exception {
    when(catalog.list()).thenReturn(List.of(new Market("^GSPC", "S&P 500", "America/New_York")));
    mvc.perform(get("/api/v1/markets"))
        .andExpect(status().isOk())
        .andExpect(header().exists("X-Request-Id"))
        .andExpect(jsonPath("$[0].symbol").value("^GSPC"))
        .andExpect(jsonPath("$[0].exchangeTimezone").value("America/New_York"));
  }

  @Test
  void reportsDatabaseFailureAsProblemDetails() throws Exception {
    when(catalog.list())
        .thenThrow(new DataAccessResourceFailureException("private connection information"));
    mvc.perform(get("/api/v1/markets"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
        .andExpect(jsonPath("$.status").value(503))
        .andExpect(jsonPath("$.detail").value("The market catalog is temporarily unavailable."));
  }
}
