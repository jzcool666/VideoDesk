// 把文本发给嵌入模型得到数值向量，检索时才能按语义相似度比较问题和视频片段。
package io.github.jzcool666.videodesk.infrastructure.model;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import io.github.jzcool666.videodesk.analysis.AgentExecutionBudget;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class EmbeddingUtils {

  private final String apiKey;
  private final String baseUrl;
  private final String model;

  private final OkHttpClient client = io.github.jzcool666.videodesk.infrastructure.ModelHttp.client(120);

  public EmbeddingUtils(
      @Value("${ai.embedding.api-key}") String apiKey,
      @Value("${ai.embedding.base-url}") String baseUrl,
      @Value("${ai.embedding.model:BAAI/bge-m3}") String model) {
    this.apiKey = apiKey;
    this.baseUrl = baseUrl.replaceAll("/+$", "");
    this.model = model;
  }

  public List<Double> embed(String text) {
    if (text == null || text.isBlank()) return List.of();
    try {
      JSONObject requestJson = new JSONObject();
      requestJson.put("model", model);
      requestJson.put("input", text);

      Request request =
          io.github.jzcool666.videodesk.infrastructure.ModelHttp.authenticated(baseUrl + "/embeddings", apiKey)
              .post(
                  RequestBody.create(
                      requestJson.toString(), MediaType.parse("application/json; charset=utf-8")))
              .build();

      var call = client.newCall(request);
      call.timeout()
          .timeout(Math.min(120000, AgentExecutionBudget.remainingMillis()), TimeUnit.MILLISECONDS);
      try (Response response = call.execute()) {
        if (!response.isSuccessful() || response.body() == null) {
          throw new IllegalStateException("Embedding API failed: " + response.code());
        }
        JSONObject json =
            JSON.parseObject(
                io.github.jzcool666.videodesk.infrastructure.ModelHttp.read(response.body(), 2000000));
        JSONArray data = json.getJSONArray("data");
        if (data == null || data.isEmpty())
          throw new IllegalStateException("Embedding data is empty");
        JSONArray values = data.getJSONObject(0).getJSONArray("embedding");
        if (values == null || values.isEmpty())
          throw new IllegalStateException("Embedding vector is empty");
        List<Double> embedding = new ArrayList<>(values.size());
        for (Object value : values) {
          embedding.add(((Number) value).doubleValue());
        }
        return embedding;
      }
    } catch (Exception e) {
      throw new IllegalStateException("Embedding 生成失败", e);
    }
  }
}
