package com.stockpredictor.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiErrors {
  private static final Logger LOG = LoggerFactory.getLogger(ApiErrors.class);

  @ExceptionHandler(DataAccessException.class)
  ProblemDetail databaseUnavailable(DataAccessException exception) {
    LOG.atWarn()
        .addKeyValue("error_type", exception.getClass().getSimpleName())
        .log("Market catalog query failed");
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.SERVICE_UNAVAILABLE, "The market catalog is temporarily unavailable.");
  }
}
