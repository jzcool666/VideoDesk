// 跟一份报告时按 Submit、Snapshot、Draft 的顺序读：用户选了哪些卡、服务端冻结了什么、模型用这些材料写出什么。
package io.github.jzcool666.videodesk.research.report;

import io.github.jzcool666.videodesk.research.ResearchModels.Evidence;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.util.List;

public final class ReportModels {
  private ReportModels() {}

  public record EvidenceRef(@NotNull @Positive Long id, @NotNull @PositiveOrZero Long version) {}

  public record Submit(
      @NotBlank @Pattern(regexp = "[a-zA-Z0-9-]{16,64}") String requestKey,
      @NotEmpty @Size(max = 20) List<@NotNull @Valid EvidenceRef> evidence) {}

  public record Retry(@NotNull @PositiveOrZero Long version) {}

  public record FrozenEvidence(Evidence card, String filename) {}

  public record Snapshot(
      int schemaVersion, String projectName, String question, List<FrozenEvidence> evidence) {}

  public record Claim(
      String text,
      @JsonDeserialize(contentUsing = ReportIdDeserializer.class) List<Long> evidenceIds) {}

  public record Section(String heading, List<Claim> claims) {}

  public record Draft(String title, List<Section> sections, List<String> limitations) {}

  public record Generated(Draft draft, String model, Integer inputTokens, Integer outputTokens) {}

  public record EditRevision(
      @NotNull @PositiveOrZero @JsonDeserialize(using = ReportIdDeserializer.class)
          Long baseRevision,
      @NotNull Draft content,
      @NotBlank @Size(max = 1000) String note) {}

  public record ConfirmRevision(
      @NotNull @Positive @JsonDeserialize(using = ReportIdDeserializer.class) Long baseRevision,
      @NotNull @AssertTrue Boolean checked,
      @NotBlank @Size(max = 1000) String note) {}

  public record Revision(
      long number, Draft content, String status, String note, LocalDateTime createdAt) {}

  public record RevisionSummary(long number, String status, String note, LocalDateTime createdAt) {}

  public record Summary(
      long id,
      long projectId,
      String status,
      int attempts,
      long version,
      String errorMessage,
      LocalDateTime createdAt) {}

  public record Detail(
      Summary task,
      Snapshot snapshot,
      Draft result,
      String model,
      Integer inputTokens,
      Integer outputTokens,
      Revision review) {
    public Detail(
        Summary task,
        Snapshot snapshot,
        Draft result,
        String model,
        Integer inputTokens,
        Integer outputTokens) {
      this(task, snapshot, result, model, inputTokens, outputTokens, null);
    }

    public Detail withReview(Revision review) {
      return new Detail(task, snapshot, result, model, inputTokens, outputTokens, review);
    }
  }

  public record Job(long id, String token, String snapshot, int attempts) {}
}
