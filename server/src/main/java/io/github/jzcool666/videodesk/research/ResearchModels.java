// Project 表示项目，Evidence 表示已经采纳的卡。
// 创建、采纳和编辑各有自己的输入类型，表单能改的字段可在这里对照。
package io.github.jzcool666.videodesk.research;

import jakarta.validation.constraints.*;
import java.time.LocalDateTime;

public final class ResearchModels {
  private ResearchModels() {}

  public record Project(
      long id, long ownerId, String name, String question, LocalDateTime createdAt, boolean archived, long version) {
    public Project(long id, long ownerId, String name, String question, LocalDateTime createdAt) {
      this(id, ownerId, name, question, createdAt, false, 0);
    }
  }

  public record ProjectSettings(@NotNull @jakarta.validation.Valid CreateProject details,
      boolean archived, @NotNull @PositiveOrZero Long version) {}

  public record ReadingAdoption(@Positive Long projectId, @jakarta.validation.Valid CreateProject newProject,
      java.util.UUID creationKey, @NotNull @jakarta.validation.Valid AdoptEvidence evidence) {}


  // 返回给工作区的一张已采纳证据卡。mediaId 和毫秒区间用于定位视频，confirmed 记录用户是否勾选了人工核验。
  // version 随卡片编辑递增；sourceVersion 则记录字幕来源的版本，方便区分卡片修改和字幕变化。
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

  // 浏览器从检索命中或阅读页带来的数据。卡片编号由数据库生成，引文摘要由服务端计算。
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
