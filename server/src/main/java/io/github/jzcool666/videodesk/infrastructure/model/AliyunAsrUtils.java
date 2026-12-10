// 语音识别适配器把音频发给配置的服务，并将响应整理成 TranscriptSegment。
// 调用方选择 transcribe 或 transcribeOnce 会影响重试次数。
package io.github.jzcool666.videodesk.infrastructure.model;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import io.github.jzcool666.videodesk.dto.TranscriptSegment;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class AliyunAsrUtils {

  private static final Logger log = LoggerFactory.getLogger(AliyunAsrUtils.class);
  private static final int MAX_ATTEMPTS = 3;

  private final String apiKey;
  private final String transcriptionUrl;
  private final String model;
  private final OkHttpClient client =
      io.github.jzcool666.videodesk.infrastructure.ModelHttp.client(180)
          .newBuilder()
          .writeTimeout(3, TimeUnit.MINUTES)
          .build();

  public AliyunAsrUtils(
      @Value("${ai.asr.api-key}") String apiKey,
      @Value("${ai.asr.url}") String transcriptionUrl,
      @Value("${ai.asr.model}") String model) {
    this.apiKey = apiKey;
    this.transcriptionUrl = transcriptionUrl;
    this.model = model;
  }

  public String audioToText(String filePath) {
    return transcribe(filePath).text();
  }

  public record Transcription(String text, List<TranscriptSegment> segments) {}

  /** Standalone durable tasks retry only on explicit user action, including network failures. */
  public Transcription transcribeOnce(String filePath) {
    File file = new File(filePath);
    if (!file.isFile()) throw new IllegalStateException("ASR audio file does not exist");
    try {
      var response = execute(file);
      String text = response.getString("text");
      if (text == null || text.isBlank()) throw new IllegalStateException("ASR 返回空文本");
      return new Transcription(text.trim(), segments(response));
    } catch (IOException error) {
      throw new IllegalStateException("ASR 单次调用失败，请手动重试", error);
    }
  }

  public Transcription transcribe(String filePath) {
    File file = new File(filePath);
    // 这里的音频是本流水线上一步用 ffmpeg 切出来的，缺失属于「意外状态」而非「调用方参数错误」，
    // 重跑流水线可以重新生成，因此用 IllegalStateException 保持它可重试，
    // 不要和下面表示「请求本身不合法、重试无意义」的 IllegalArgumentException 混用。
    if (!file.isFile()) throw new IllegalStateException("ASR audio file does not exist");

    Exception lastError = null;
    for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
      try {
        var response = execute(file);
        String text = response.getString("text");
        if (text == null || text.isBlank()) throw new IllegalStateException("ASR 返回空文本");
        return new Transcription(text.trim(), segments(response));
      } catch (IOException e) {
        lastError = e;
        log.warn("asr_attempt_failed attempt={} file={}", attempt + 1, file.getName(), e);
        if (attempt < MAX_ATTEMPTS - 1) waitBeforeRetry(attempt);
      }
    }
    throw new IllegalStateException("ASR 调用失败，已达到最大重试次数", lastError);
  }

  static List<TranscriptSegment> segments(JSONObject response) {
    var values = response.getJSONArray("segments");
    if (values == null || values.isEmpty()) return List.of();
    if (values.size() > 2000) throw new IllegalArgumentException("ASR句段超出限制");
    List<TranscriptSegment> result = new ArrayList<>();
    long previous = -1;
    for (int i = 0; i < values.size(); i++) {
      var cue = values.getJSONObject(i);
      var a = cue.get("start");
      var b = cue.get("end");
      if (!(a instanceof Number) || !(b instanceof Number))
        throw new IllegalArgumentException("ASR句段缺少时间");
      double start = ((Number) a).doubleValue(), end = ((Number) b).doubleValue();
      String text = cue.getString("text");
      long ms = Math.round(start * 1000), until = Math.round(end * 1000);
      if (!Double.isFinite(start)
          || !Double.isFinite(end)
          || ms < previous
          || ms < 0
          || until <= ms
          || until > 61000
          || text == null
          || text.isBlank()
          || text.length() > 12000) throw new IllegalArgumentException("ASR句段格式无效");
      result.add(new TranscriptSegment(ms, until, text));
      previous = ms;
    }
    return List.copyOf(result);
  }

  private JSONObject execute(File file) throws IOException {
    RequestBody requestBody =
        new MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                file.getName(),
                RequestBody.create(file, MediaType.parse("application/octet-stream")))
            .addFormDataPart("model", model)
            .build();
    Request request =
        io.github.jzcool666.videodesk.infrastructure.ModelHttp.authenticated(transcriptionUrl, apiKey)
            .post(requestBody)
            .build();

    try (Response response = client.newCall(request).execute()) {
      String body = io.github.jzcool666.videodesk.infrastructure.ModelHttp.read(response.body(), 2000000);
      if (response.isSuccessful()) {
        JSONObject json = JSON.parseObject(body);
        return json;
      }
      if (response.code() == 429 || response.code() >= 500) {
        throw new RetryableAsrException("ASR transient HTTP " + response.code());
      }
      // 非 429/5xx 的失败源于请求本身（参数、鉴权、音频格式不支持），重投多少次都不会变好。
      // 用 IllegalArgumentException 让上层能识别为「不可重试」，避免整条流水线空转重试。
      throw new IllegalArgumentException("ASR request rejected with HTTP " + response.code());
    }
  }

  private void waitBeforeRetry(int attempt) {
    try {
      Thread.sleep(1_000L << attempt);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("ASR retry interrupted", e);
    }
  }

  private static class RetryableAsrException extends IOException {
    private RetryableAsrException(String message) {
      super(message);
    }
  }
}
