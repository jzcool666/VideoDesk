// 用视频、来源版本和模型身份限定向量查询的范围。模型或原文换过后，这些条件防止旧向量参与本次排名。
package io.github.jzcool666.videodesk.retrieval;

import io.github.jzcool666.videodesk.dto.VideoChunk;
import io.github.jzcool666.videodesk.infrastructure.ModelHttp;
import io.github.jzcool666.videodesk.infrastructure.retrieval.QdrantVectorStore.VectorHit;
import com.fasterxml.jackson.databind.*;
import java.util.*;
import okhttp3.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Immutable generation ids prevent late uploads from overwriting the active source index. */
@Component
public class VersionedVectorIndex {
  private final String url, key, prefix;
  private final boolean enabled;
  private final ObjectMapper json;
  private final OkHttpClient http = ModelHttp.client(20);

  public VersionedVectorIndex(
      @Value("${vector.qdrant.url}") String url,
      @Value("${vector.qdrant.api-key:}") String key,
      @Value("${vector.qdrant.collection:video_chunks}") String prefix,
      @Value("${vector.qdrant.enabled:true}") boolean enabled,
      ObjectMapper json) {
    if (!prefix.matches("[A-Za-z0-9_-]{1,64}"))
      throw new IllegalArgumentException("Invalid collection prefix");
    this.url = url.replaceAll("/+$", "");
    this.key = key;
    this.prefix = prefix;
    this.enabled = enabled;
    this.json = json;
  }

  // 向量维度及模型身份参与集合名的生成。这样模型换代后，维度不同或含义不同的向量不会进入同一检索集合。
  private String collection(String identity, int dimension) {
    return prefix + "_" + identity.substring(0, 16) + "_" + dimension;
  }

  // 向量集合可以容纳多个视频；查询还要按媒体与来源版本过滤，才会返回当前时间轴的片段。
  private Object filter(long media, String source) {
    return Map.of(
        "must",
        List.of(
            Map.of("key", "mediaId", "match", Map.of("value", media)),
            Map.of("key", "sourceVersion", "match", Map.of("value", source))));
  }

  private JsonNode call(String path, String method, Object value, boolean missingAllowed) {
    try {
      var request = new Request.Builder().url(url + path);
      if (!key.isBlank()) request.header("api-key", key);
      if ("GET".equals(method)) request.get();
      else
        request.method(
            method,
            RequestBody.create(json.writeValueAsString(value), MediaType.get("application/json")));
      try (var response = http.newCall(request.build()).execute()) {
        if (response.code() == 404 && missingAllowed) return null;
        if (!response.isSuccessful())
          throw new IllegalStateException("Vector service returned HTTP " + response.code());
        return json.readTree(ModelHttp.read(response.body(), 2_000_000));
      }
    } catch (Exception e) {
      throw new IllegalStateException("Vector service request failed", e);
    }
  }

  public boolean replace(long media, String source, String identity, List<VideoChunk> chunks) {
    if (!enabled) return false;
    int dimension = chunks.getFirst().embedding().size();
    String collection = collection(identity, dimension);
    if (call("/collections/" + collection, "GET", null, true) == null)
      call(
          "/collections/" + collection,
          "PUT",
          Map.of("vectors", Map.of("size", dimension, "distance", "Cosine")),
          false);
    var points = new ArrayList<Object>();
    for (var chunk : chunks)
      points.add(
          Map.of(
              "id",
              UUID.nameUUIDFromBytes(
                      (media + ":" + source + ":" + chunk.startMs() + ":" + chunk.endMs())
                          .getBytes(java.nio.charset.StandardCharsets.UTF_8))
                  .toString(),
              "vector",
              chunk.embedding(),
              "payload",
              Map.of(
                  "mediaId",
                  media,
                  "sourceVersion",
                  source,
                  "startMs",
                  chunk.startMs(),
                  "endMs",
                  chunk.endMs())));
    call(
        "/collections/" + collection + "/points?wait=true", "PUT", Map.of("points", points), false);
    return true;
  }

  public boolean exists(long media, String source, String identity, int dimension) {
    if (!enabled) return false;
    var response =
        call(
            "/collections/" + collection(identity, dimension) + "/points/count",
            "POST",
            Map.of("filter", filter(media, source), "exact", true),
            true);
    return response != null && response.path("result").path("count").asLong() > 0;
  }

  public List<VectorHit> search(
      long media, String source, String identity, List<Double> vector, int limit) {
    if (!enabled) return List.of();
    var response =
        call(
            "/collections/" + collection(identity, vector.size()) + "/points/query",
            "POST",
            Map.of(
                "query",
                vector,
                "filter",
                filter(media, source),
                "limit",
                limit,
                "with_payload",
                true),
            true);
    if (response == null) return List.of();
    var hits = new ArrayList<VectorHit>();
    for (var hit : response.path("result").path("points")) {
      var payload = hit.path("payload");
      hits.add(
          new VectorHit(
              payload.path("startMs").asLong(),
              payload.path("endMs").asLong(),
              hit.path("score").asDouble()));
    }
    return hits;
  }

  public void deleteMedia(long media) {
    if (!enabled) return;
    var response = call("/collections", "GET", null, false);
    for (var item : response.path("result").path("collections")) {
      String name = item.path("name").asText();
      if (!name.matches(java.util.regex.Pattern.quote(prefix) + "_[0-9a-f]{16}_[0-9]+")) continue;
      var scope =
          Map.of("must", List.of(Map.of("key", "mediaId", "match", Map.of("value", media))));
      call(
          "/collections/" + name + "/points/delete?wait=true",
          "POST",
          Map.of("filter", scope),
          true);
    }
  }
}
