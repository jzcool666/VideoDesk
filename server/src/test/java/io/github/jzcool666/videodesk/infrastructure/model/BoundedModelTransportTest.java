// 模拟模型返回超大的响应，检查 SDK 客户端是否在读取过程中触发大小限制。
package io.github.jzcool666.videodesk.infrastructure.model;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.exception.NonRetriableException;
import dev.langchain4j.http.client.*;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class BoundedModelTransportTest {
  @Test
  void sdkTransportRejectsOversizedResponseWithoutRetry() throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    var requests = new AtomicInteger();
    server.createContext(
        "/",
        exchange -> {
          requests.incrementAndGet();
          exchange.getRequestBody().readAllBytes();
          byte[] body = new byte[2000001];
          exchange.sendResponseHeaders(200, body.length);
          try {
            exchange.getResponseBody().write(body);
          } finally {
            exchange.close();
          }
        });
    server.start();
    try {
      var request =
          HttpRequest.builder()
              .method(HttpMethod.POST)
              .url("http://127.0.0.1:" + server.getAddress().getPort() + "/")
              .body("{}")
              .build();
      assertThrows(
          NonRetriableException.class,
          () -> new BoundedModelHttpClientBuilder().build().execute(request));
      assertEquals(1, requests.get());
    } finally {
      server.stop(0);
    }
  }
}
