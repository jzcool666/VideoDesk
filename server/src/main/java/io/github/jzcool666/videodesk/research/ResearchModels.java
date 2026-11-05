package io.github.jzcool666.videodesk.research;

import jakarta.validation.constraints.*;
import java.time.LocalDateTime;

public final class ResearchModels {
  private ResearchModels() {}

  public record Project(
      long id, long ownerId, String name, String question, LocalDateTime createdAt) {}

  public record Evidence(
      long id,
      long projectId,
      long mediaId,
      long startMs,
      long endMs,
      String source,
      String quote,
      String quoteHash,
      String note,
      String tag,
      boolean confirmed,
      long version,
      LocalDateTime createdAt,
      @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String sourceVersion) {
      public Evidence(long id,long projectId,long mediaId,long startMs,long endMs,String source,String quote,String quoteHash,String note,String tag,boolean confirmed,long version,LocalDateTime createdAt){
          this(id,projectId,mediaId,startMs,endMs,source,quote,quoteHash,note,tag,confirmed,version,createdAt,null);
      }
  }

  public record CreateProject(
      @NotBlank @Size(max = 120) String name, @NotBlank @Size(max = 2000) String question) {}

  public record LinkMedia(@NotNull @Positive Long mediaId) {}

  public record AdoptEvidence(
      @NotNull @Positive Long mediaId,
      @PositiveOrZero long startMs,
      @Positive long endMs,
      @NotBlank @Pattern(regexp = "ASR|OCR|SUBTITLE") String source,
      @NotBlank @Size(max = 12000) String quote,
      @Size(max=100) String subtitleVersion) {
      public AdoptEvidence(Long mediaId,long startMs,long endMs,String source,String quote){this(mediaId,startMs,endMs,source,quote,null);}
  }

  public record EditEvidence(
      @NotNull @Size(max = 4000) String note,
      @NotNull @Size(max = 80) String tag,
      boolean confirmed,
      @NotNull @PositiveOrZero Long version) {}
}
