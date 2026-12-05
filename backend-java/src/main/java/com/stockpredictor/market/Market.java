package com.stockpredictor.market;

import io.swagger.v3.oas.annotations.media.Schema;

/** A supported index and the exchange timezone used by the platform. */
@Schema(requiredProperties = {"symbol", "name", "exchangeTimezone"})
public record Market(String symbol, String name, String exchangeTimezone) {}
