// 修改模型配置或语义版本，检查索引身份跟着变化；另用受限响应流验证读取大小边界。
package io.github.jzcool666.videodesk.retrieval;

import static org.junit.jupiter.api.Assertions.*;

import io.github.jzcool666.videodesk.infrastructure.ModelHttp;
import okhttp3.*;
import org.junit.jupiter.api.Test;

class IndexContractTest {
  @Test
  void identityIncludesProviderModelAndExplicitSemanticRevision() {
    var first = new EmbeddingIdentity("https://example.test/v1/", "model", "v1");
    assertEquals(
        first.fingerprint(),
        new EmbeddingIdentity("https://example.test/v1", "model", "v1").fingerprint());
    assertNotEquals(
        first.fingerprint(),
        new EmbeddingIdentity("https://example.test/v1", "other", "v1").fingerprint());
    assertNotEquals(
        first.fingerprint(),
        new EmbeddingIdentity("https://example.test/v1", "model", "v2").fingerprint());
    assertFalse(first.configId().contains("example.test"));
  }

  @Test
  void responseLimitIsEnforcedWhileReadingNotAfterAllocation() throws Exception {
    try (var body = ResponseBody.create("abcde", MediaType.get("text/plain"))) {
      assertThrows(ModelHttp.ResponseLimitException.class, () -> ModelHttp.read(body, 4));
    }
    try (var body = ResponseBody.create("abcd", MediaType.get("text/plain"))) {
      assertEquals("abcd", ModelHttp.read(body, 4));
    }
  }
}
