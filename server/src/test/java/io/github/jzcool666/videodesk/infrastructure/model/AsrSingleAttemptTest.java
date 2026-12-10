// 用本地 HTTP 服务记录请求次数，检查独立转写遇到供应商错误时只进行本次显式调用。
package io.github.jzcool666.videodesk.infrastructure.model;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class AsrSingleAttemptTest {
  @Test
  void standaloneAsrDoesNotAutomaticallyRepeatPaidRequests() throws Exception {
    var requests = new AtomicInteger();
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/transcribe",
        exchange -> {
          requests.incrementAndGet();
          exchange.getRequestBody().readAllBytes();
          exchange.sendResponseHeaders(503, -1);
          exchange.close();
        });
    server.start();
    var file = Files.createTempFile("asr-contract-", ".mp3");
    try {
      Files.write(file, new byte[] {1, 2, 3});
      var asr =
          new AliyunAsrUtils(
              "fixture-only",
              "http://127.0.0.1:" + server.getAddress().getPort() + "/transcribe",
              "fixture");
      assertThrows(IllegalStateException.class, () -> asr.transcribeOnce(file.toString()));
      assertEquals(1, requests.get());
    } finally {
      server.stop(0);
      Files.deleteIfExists(file);
    }
  }
}
