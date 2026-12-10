// 一次搜索返回各视频的状态和跨视频命中列表。保留 mediaId 后，即使用户切换了播放器，采纳也能找回正确的视频。
package io.github.jzcool666.videodesk.research.search;

import io.github.jzcool666.videodesk.dto.VideoEvidenceHit;
import jakarta.validation.constraints.*;
import java.util.List;

public final class ProjectSearchModels {
  private ProjectSearchModels() {}

  public record Query(
      @NotBlank @Size(max = 500) String query,
      @NotEmpty @Size(max = 5) List<@NotNull @Positive Long> mediaIds) {}

  public record Source(
      long mediaId, String filename, String status, String method, String message, int hitCount) {}

  public record Hit(long mediaId, String filename, double relevance, VideoEvidenceHit evidence) {}

  public record Result(String query, List<Source> sources, List<Hit> hits, List<String> warnings) {}
}
