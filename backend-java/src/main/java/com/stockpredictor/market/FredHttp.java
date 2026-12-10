package com.stockpredictor.market;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ThreadLocalRandom;

final class FredHttp {
  private FredHttp() {}

  static String get(URI uri, int maxBytes) throws InterruptedException, IOException {
    for (int attempt = 1; ; attempt++) {
      try {
        return download(uri, maxBytes);
      } catch (IOException failure) {
        if (attempt == 3) {
          // Transport exceptions can embed the request URL and its API key.
          throw new IOException("FRED transport failed");
        }
        Thread.sleep(ThreadLocalRandom.current().nextLong(250, 750) * attempt);
      }
    }
  }

  private static String download(URI uri, int maxBytes) throws IOException {
    var connection = (HttpURLConnection) uri.toURL().openConnection();
    connection.setConnectTimeout(5000);
    connection.setReadTimeout(10000);
    connection.setInstanceFollowRedirects(false);
    try {
      int status = connection.getResponseCode();
      if (status == 429 || status >= 500) {
        throw new IOException("FRED transient HTTP error");
      }
      if (status != 200) {
        throw new IllegalArgumentException("FRED returned HTTP " + status);
      }
      try (var body = connection.getInputStream()) {
        byte[] bytes = body.readNBytes(maxBytes + 1);
        if (bytes.length > maxBytes) {
          throw new IllegalArgumentException("FRED payload exceeds the size limit");
        }
        return new String(bytes, StandardCharsets.UTF_8);
      }
    } finally {
      connection.disconnect();
    }
  }
}
