// 用本机 HTTP 服务模拟报告模型。比较成功、限流、认证失败和错误引用编号，观察返回结构与可重试标记。
package io.github.jzcool666.videodesk.research.report;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ReportModelHttpTest {
  HttpServer server;
  ObjectMapper json = new ObjectMapper().findAndRegisterModules();
  AtomicInteger requests = new AtomicInteger();
  AtomicReference<String> received = new AtomicReference<>();

  DeepSeekReportModel client(int status, String body) throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/v1/chat/completions",
        exchange -> {
          requests.incrementAndGet();
          received.set(
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(status, bytes.length);
          exchange.getResponseBody().write(bytes);
          exchange.close();
        });
    server.start();
    return new DeepSeekReportModel(
        "test-only",
        "http://127.0.0.1:" + server.getAddress().getPort() + "/v1",
        "test-model",
        json);
  }

  @AfterEach
  void close() {
    if (server != null) server.stop(0);
  }

  String response(String finish, String content) throws Exception {
    return json.writeValueAsString(
        Map.of(
            "model",
            "returned-model",
            "choices",
            List.of(Map.of("finish_reason", finish, "message", Map.of("content", content))),
            "usage",
            Map.of("prompt_tokens", 10, "completion_tokens", 20)));
  }

  @Test
  void structuredReplyAndUsageAreParsedWithoutExecutingInput() throws Exception {
    String content = json.writeValueAsString(ReportSafetyTest.draft(List.of(7L)));
    var result = client(200, response("stop", content)).generate(ReportSafetyTest.snapshot());
    assertEquals(10, result.inputTokens());
    assertEquals("returned-model", result.model());
    assertEquals("test-model", json.readTree(received.get()).path("model").asText());
    assertEquals(
        "system", json.readTree(received.get()).path("messages").path(0).path("role").asText());
  }

  @Test
  void throttlingIsClassifiedForDurableRetryWithoutHiddenHttpRetries() throws Exception {
    var failure =
        assertThrows(
            ReportModel.Failure.class,
            () -> client(429, "{}").generate(ReportSafetyTest.snapshot()));
    assertTrue(failure.retryable());
    assertEquals(1, requests.get());
  }

  @Test
  void authenticationFailureIsTerminal() throws Exception {
    var failure =
        assertThrows(
            ReportModel.Failure.class,
            () -> client(401, "{}").generate(ReportSafetyTest.snapshot()));
    assertFalse(failure.retryable());
    assertEquals(1, requests.get());
  }

  @Test
  void fractionalCitationCannotBeCoercedToAnExistingId() throws Exception {
    String fractional =
        json.writeValueAsString(ReportSafetyTest.draft(List.of(7L))).replace("[7]", "[7.5]");
    assertFalse(
        assertThrows(
                ReportModel.Failure.class,
                () ->
                    client(200, response("stop", fractional)).generate(ReportSafetyTest.snapshot()))
            .retryable());
  }

  @Test
  void truncatedOrMalformedContentCannotPublish() throws Exception {
    var failure =
        assertThrows(
            ReportModel.Failure.class,
            () -> client(200, response("length", "{}")).generate(ReportSafetyTest.snapshot()));
    assertFalse(failure.retryable());
    server.stop(0);
    server = null;
    assertFalse(
        assertThrows(
                ReportModel.Failure.class,
                () ->
                    client(200, response("stop", "not JSON")).generate(ReportSafetyTest.snapshot()))
            .retryable());
  }
}
