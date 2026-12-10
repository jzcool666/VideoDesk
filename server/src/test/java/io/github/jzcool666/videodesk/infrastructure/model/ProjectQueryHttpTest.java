// 模拟模型接口的失败、无效 JSON 和超时，验证检索准备阶段的调用次数及剩余预算。
package io.github.jzcool666.videodesk.infrastructure.model;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import io.github.jzcool666.videodesk.analysis.AgentExecutionBudget;
import io.github.jzcool666.videodesk.analysis.AgentTelemetry;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

class ProjectQueryHttpTest {
  @Test
  void projectPlannerDoesNotRetryProviderFailureOrBadJson() throws Exception {
    for (boolean badJson : new boolean[] {false, true}) {
      var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
      var calls = new AtomicInteger();
      server.createContext(
          "/v1/chat/completions",
          exchange -> {
            calls.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            String body =
                badJson
                    ? "{\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"not"
                          + " json\"},\"finish_reason\":\"stop\"}]}"
                    : "{\"error\":{\"message\":\"fixture unavailable\"}}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(badJson ? 200 : 503, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
          });
      server.start();
      var executor = new ThreadPoolTaskExecutor();
      executor.setCorePoolSize(1);
      executor.initialize();
      try {
        var llm =
            new DeepSeekUtils(
                "fixture",
                "http://127.0.0.1:" + server.getAddress().getPort() + "/v1",
                "fixture-model",
                5,
                0,
                0,
                0,
                mock(AgentTelemetry.class),
                new ObjectMapper(),
                executor);
        assertThrows(IllegalStateException.class, () -> llm.planProjectRetrieval("Orion"));
        assertEquals(1, calls.get());
      } finally {
        executor.shutdown();
        server.stop(0);
      }
    }
  }

  @Test
  void embeddingHttpCallActuallyHonorsTheRemainingBudget() throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    var calls = new AtomicInteger();
    server.createContext(
        "/v1/embeddings",
        exchange -> {
          int attempt = calls.incrementAndGet();
          exchange.getRequestBody().readAllBytes();
          if (attempt == 1) {
            byte[] body = "{\"data\":[{\"embedding\":[1,0]}]}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
          } else {
            try {
              Thread.sleep(1500);
            } catch (InterruptedException ignored) {
              Thread.currentThread().interrupt();
            }
          }
          exchange.close();
        });
    server.start();
    try {
      var embedding =
          new EmbeddingUtils(
              "fixture",
              "http://127.0.0.1:" + server.getAddress().getPort() + "/v1",
              "fixture-model");
      assertEquals(2, embedding.embed("Warm up transport").size());
      long start = System.nanoTime();
      try (var ignored = AgentExecutionBudget.open(500)) {
        assertThrows(IllegalStateException.class, () -> embedding.embed("Orion"));
      }
      assertTrue(
          (System.nanoTime() - start) / 1_000_000 < 1500,
          "call should end before the legacy 120 second timeout");
      assertEquals(2, calls.get());
    } finally {
      server.stop(0);
    }
  }
}
