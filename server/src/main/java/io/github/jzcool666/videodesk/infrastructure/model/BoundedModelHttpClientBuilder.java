// 为模型 SDK 提供 HTTP 传输。跟进 execute 可以看到连接、读取超时和响应体大小如何受限。
package io.github.jzcool666.videodesk.infrastructure.model;

import io.github.jzcool666.videodesk.infrastructure.ModelHttp;
import dev.langchain4j.exception.HttpException;
import dev.langchain4j.exception.NonRetriableException;
import dev.langchain4j.http.client.*;
import dev.langchain4j.http.client.sse.*;
import java.io.IOException;
import java.time.Duration;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;

/**
 * Bounded transport for the Agent's non-streaming SDK calls; business retries remain in the Agent.
 */
public final class BoundedModelHttpClientBuilder implements HttpClientBuilder {
  private Duration connect = Duration.ofSeconds(15), read = Duration.ofSeconds(300);

  @Override
  public Duration connectTimeout() {
    return connect;
  }

  @Override
  public Duration readTimeout() {
    return read;
  }

  @Override
  public HttpClientBuilder connectTimeout(Duration value) {
    connect = value;
    return this;
  }

  @Override
  public HttpClientBuilder readTimeout(Duration value) {
    read = value;
    return this;
  }

  @Override
  public HttpClient build() {
    var transport =
        ModelHttp.client(Math.max(1, read.toSeconds()))
            .newBuilder()
            .connectTimeout(connect)
            .build();
    return new HttpClient() {
      @Override
      public SuccessfulHttpResponse execute(HttpRequest request) {
        if (!request.formDataFiles().isEmpty() || !request.formDataFields().isEmpty())
          throw new NonRetriableException("Agent transport only supports JSON requests");
        var builder = new Request.Builder().url(request.url());
        request
            .headers()
            .forEach((name, values) -> values.forEach(value -> builder.addHeader(name, value)));
        var body =
            request.body() == null
                ? null
                : RequestBody.create(
                    request.body(), MediaType.get("application/json; charset=utf-8"));
        builder.method(request.method().name(), body);
        try (var response = transport.newCall(builder.build()).execute()) {
          String content = ModelHttp.read(response.body(), 2000000);
          if (!response.isSuccessful())
            throw new HttpException(response.code(), "Model HTTP " + response.code());
          return SuccessfulHttpResponse.builder()
              .statusCode(response.code())
              .headers(response.headers().toMultimap())
              .body(content)
              .build();
        } catch (ModelHttp.ResponseLimitException error) {
          throw new NonRetriableException("Model response exceeds limit", error);
        } catch (IOException error) {
          throw new dev.langchain4j.exception.RetriableException("Model transport failed", error);
        }
      }

      @Override
      public void execute(
          HttpRequest request, ServerSentEventParser parser, ServerSentEventListener listener) {
        throw new UnsupportedOperationException("Agent uses non-streaming completions");
      }
    };
  }
}
