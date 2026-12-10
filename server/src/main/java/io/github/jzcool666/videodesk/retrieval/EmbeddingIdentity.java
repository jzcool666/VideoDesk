// 向量的含义依赖服务配置、模型和版本。fingerprint 将三者变成一个标记，供索引判断已有向量能否继续复用。
package io.github.jzcool666.videodesk.retrieval;

import io.github.jzcool666.videodesk.parsing.SourceVersions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public record EmbeddingIdentity(String configId, String model, String revision) {
  public EmbeddingIdentity(
      @Value("${ai.embedding.base-url}") String configId,
      @Value("${ai.embedding.model:BAAI/bge-m3}") String model,
      @Value("${ai.embedding.revision:v1}") String revision) {
    if (model == null
        || model.isBlank()
        || model.length() > 160
        || revision == null
        || revision.isBlank()
        || revision.length() > 64)
      throw new IllegalArgumentException("Embedding model/revision is invalid");
    this.configId = SourceVersions.digest(configId.replaceAll("/+$", ""));
    this.model = model;
    this.revision = revision;
  }

  public String fingerprint() {
    return SourceVersions.digest(configId + "\n" + model + "\n" + revision);
  }
}
