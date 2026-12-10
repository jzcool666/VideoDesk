// 跨视频搜索先验证所有选中的资料，再逐个收集可检索片段。问题只准备一次，各来源独立搜索，最后合并排序。
package io.github.jzcool666.videodesk.research.search;

import static io.github.jzcool666.videodesk.research.search.ProjectSearchModels.*;

import io.github.jzcool666.videodesk.ai.AiQuotaService;
import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.dto.MediaSummary;
import io.github.jzcool666.videodesk.dto.VideoChunk;
import io.github.jzcool666.videodesk.dto.VideoContext;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.media.MediaService;
import io.github.jzcool666.videodesk.research.ResearchRepository;
import io.github.jzcool666.videodesk.research.ResearchService;
import io.github.jzcool666.videodesk.retrieval.VideoEvidenceRetrievalService;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class ProjectSearchService {
  private static final Logger log = LoggerFactory.getLogger(ProjectSearchService.class);
  private final ResearchService research;
  private final ResearchRepository projects;
  private final MediaService media;
  private final io.github.jzcool666.videodesk.parsing.ParsedMediaReader checkpoints;
  private final io.github.jzcool666.videodesk.retrieval.MediaIndexService indexes;
  private final VideoEvidenceRetrievalService retrieval;
  private final AiQuotaService dispatch;

  public ProjectSearchService(
      ResearchService research,
      ResearchRepository projects,
      MediaService media,
      io.github.jzcool666.videodesk.parsing.ParsedMediaReader checkpoints,
      VideoEvidenceRetrievalService retrieval,
      AiQuotaService dispatch, io.github.jzcool666.videodesk.retrieval.MediaIndexService indexes) {
    this.research = research;
    this.projects = projects;
    this.media = media;
    this.checkpoints = checkpoints;
    this.retrieval = retrieval;
    this.dispatch = dispatch;this.indexes=indexes;
  }

  public Result search(long user, long project, Query input) {
    research.requireProject(user, project);
    var ids = input.mediaIds();
    if (ids.isEmpty() || ids.size() > 5 || new HashSet<>(ids).size() != ids.size())
      throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "请选择1–5个不同的视频");
    var linked = new HashMap<Long, MediaSummary>();
    projects.media(project).forEach(m -> linked.put(m.id(), m));
    // Validate the entire scope before any checkpoint reads or paid calls.
    for (long id : ids) {
      if (!linked.containsKey(id))
        throw new BusinessException(ErrorCode.CONFLICT, "所选视频已不在项目中，请刷新检索范围");
      media.requireOwnedMedia(id, user);
    }
    // states 记录每个视频能否搜索，prepared 只收集有文字的分块。一份视频还没解析好，其余视频仍可返回命中。
    Map<Long, Source> states = new LinkedHashMap<>();
    Map<Long, List<VideoChunk>> prepared = new LinkedHashMap<>();
    for (long id : ids.stream().sorted().toList()) {
      String filename = linked.get(id).displayTitle();
      try {
        var context = checkpoints.read(id);
        if (context == null) {
          states.put(id, new Source(id, filename, "NOT_READY", "NONE", "尚无解析内容，请先完成视频分析或转写", 0));
          continue;
        }
        var segments =
            context.segments().stream()
                .filter(
                    s ->
                        !s.transcript().isBlank()
                            || s.ocrTexts().stream().anyMatch(t -> !t.isBlank()))
                .toList();
        if (segments.isEmpty()) {
          states.put(id, new Source(id, filename, "EMPTY", "NONE", "解析中没有可检索文字", 0));
          continue;
        }
        List<VideoChunk> chunks=indexes.chunks(id,segments);
        prepared.put(id, chunks);
        states.put(id, new Source(id, filename, "SEARCHED", "PENDING", "", 0));
      } catch (RuntimeException failure) {
        log.warn("project_source_read_failed project={} media={}", project, id);
        states.put(id, new Source(id, filename, "FAILED", "NONE", "读取解析失败，请稍后重试；其他资料仍可检索", 0));
      }
    }
    List<Hit> hits = new ArrayList<>();
    List<String> warnings = new ArrayList<>();
    String query = input.query().strip();
    if (!prepared.isEmpty()) {
      dispatch.requireAiQuota(user);
      var planned = retrieval.prepareProjectQuery(query);
      if (planned.intentFallback()) warnings.add("查询改写暂不可用，已按原问题检索；可尝试更明确的关键词");
      if (planned.embeddingFallback()) warnings.add("查询向量暂不可用，本次使用关键词检索");
      for (var entry : prepared.entrySet()) {
        long id = entry.getKey();
        var source = states.get(id);
        try {
          boolean vector =
              !planned.embedding().isEmpty()
                  && entry.getValue().stream()
                      .anyMatch(
                          c ->
                              c.embedding().size() == planned.embedding().size()
                                  && c.embedding().stream().allMatch(Double::isFinite));
          var found = retrieval.searchProject(planned, entry.getValue());
          found.forEach(h -> hits.add(new Hit(id, source.filename(), h.score(), h.evidence())));
          states.put(
              id,
              new Source(
                  id,
                  source.filename(),
                  "SEARCHED",
                  vector ? "HYBRID_LOCAL" : "KEYWORD",
                  vector ? "混合检索已完成" : "使用原文关键词检索：该资料没有可用的匹配向量",
                  found.size()));
        } catch (RuntimeException failure) {
          log.warn("project_source_search_failed project={} media={}", project, id);
          states.put(
              id, new Source(id, source.filename(), "FAILED", "NONE", "本视频检索失败，其他资料结果仍保留", 0));
        }
      }
    }
    // 把不同视频的候选片段放在一起排序。用户点击某条命中的「采纳」后，才进入 ResearchService.adopt 写卡。
    hits.sort(
        Comparator.comparingDouble(Hit::relevance)
            .reversed()
            .thenComparingLong(Hit::mediaId)
            .thenComparingLong(h -> h.evidence().startMs()));
    return new Result(
        query, List.copyOf(states.values()), List.copyOf(hits), List.copyOf(warnings));
  }

  private boolean sameSegments(List<VideoChunk> chunks, List<VideoContext.VideoSegment> segments) {
    var raw = chunks.stream().flatMap(c -> c.rawSegments().stream()).toList();
    // Don't rank old text/vectors after a new transcription; fall back to current original text.
    return raw.size() == segments.size() && new HashSet<>(raw).equals(new HashSet<>(segments));
  }
}
