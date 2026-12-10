// 外部模型适配器共用的 HTTP 操作。read 在读取响应时限制大小，防止异常响应占满内存。
package io.github.jzcool666.videodesk.infrastructure;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import okhttp3.*;

/** Shared wire concerns only; prompts, validators and paid retry policies remain in each model. */
public final class ModelHttp {
  private ModelHttp() {}

  public static class ResponseLimitException extends IOException {
    public ResponseLimitException() {
      super("Model response exceeds limit");
    }
  }

  public static OkHttpClient client(long seconds) {
    return new OkHttpClient.Builder()
        .callTimeout(seconds, TimeUnit.SECONDS)
        .connectTimeout(Math.min(15, seconds), TimeUnit.SECONDS)
        .readTimeout(seconds, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build();
  }

  public static Request.Builder authenticated(String url, String key) {
    return new Request.Builder().url(url).header("Authorization", "Bearer " + key);
  }

  public static String read(ResponseBody body, int limit) throws IOException {
    if (body == null) throw new IOException("Empty model response");
    byte[] bytes = body.byteStream().readNBytes(limit + 1);
    if (bytes.length > limit) throw new ResponseLimitException();
    return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
  }
}
