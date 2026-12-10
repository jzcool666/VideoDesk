// 把已解析、未解析和读取失败的视频放在同一项目中，检查各来源状态、检索调用次数和结果顺序。
package io.github.jzcool666.videodesk.research.search;

import static io.github.jzcool666.videodesk.research.search.ProjectSearchModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import io.github.jzcool666.videodesk.ai.AiQuotaService;
import io.github.jzcool666.videodesk.analysis.AgentCheckpointService;
import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.dto.MediaSummary;
import io.github.jzcool666.videodesk.dto.VideoChunk;
import io.github.jzcool666.videodesk.dto.VideoContext;
import io.github.jzcool666.videodesk.dto.VideoEvidenceHit;
import io.github.jzcool666.videodesk.dto.VideoRetrievalIntent;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.media.MediaService;
import io.github.jzcool666.videodesk.research.ResearchRepository;
import io.github.jzcool666.videodesk.research.ResearchService;
import io.github.jzcool666.videodesk.retrieval.VideoEvidenceRetrievalService;
import io.github.jzcool666.videodesk.retrieval.VideoEvidenceRetrievalService.PreparedQuery;
import io.github.jzcool666.videodesk.retrieval.VideoEvidenceRetrievalService.RankedEvidence;

import java.time.LocalDateTime;
import java.util.*;
import org.junit.jupiter.api.Test;

class ProjectSearchTest {
  final ResearchService research = mock(ResearchService.class);
  final ResearchRepository projects = mock(ResearchRepository.class);
  final MediaService media = mock(MediaService.class);
  final AgentCheckpointService checkpoints = mock(AgentCheckpointService.class);
  final VideoEvidenceRetrievalService retrieval = mock(VideoEvidenceRetrievalService.class);
  final AiQuotaService dispatch = mock(AiQuotaService.class);
  final io.github.jzcool666.videodesk.retrieval.MediaIndexService indexes=mock(io.github.jzcool666.videodesk.retrieval.MediaIndexService.class);
  { when(indexes.chunks(anyLong(),anyList())).thenAnswer(call->{
      List<VideoContext.VideoSegment> segments=call.getArgument(1);
      return segments.stream().map(segment->new VideoChunk(segment.startMs(),segment.endMs(),segment.transcript(),List.of(),List.of(segment),List.of())).toList();
  }); }
  final ProjectSearchService service =
      new ProjectSearchService(research, projects, media, id->io.github.jzcool666.videodesk.parsing.ParsedMedia.of(checkpoints.loadContext(id)), retrieval, dispatch, indexes);
  final PreparedQuery prepared =
      new PreparedQuery(
          new VideoRetrievalIntent("Orion", List.of("Orion"), List.of()),
          List.of(1.0, 0.0),
          false,
          false);

  VideoContext context(String text) {
    return new VideoContext(
        "fixture",
        "",
        List.of(new VideoContext.VideoSegment(0, 60000, text, List.of(), List.of())));
  }

  void linked(int count) {
    when(projects.media(1))
        .thenReturn(
            java.util.stream.LongStream.rangeClosed(1, count)
                .mapToObj(
                    id ->
                        new MediaSummary(id, "clip-" + id, "COMPLETED", null, LocalDateTime.now()))
                .toList());
  }

  @Test
  void unknownOrForeignScopeRejectedBeforeAnyModelCall() {
    linked(1);
    assertEquals(
        ErrorCode.CONFLICT,
        assertThrows(
                BusinessException.class,
                () -> service.search(2, 1, new Query("Orion", List.of(1L, 9L))))
            .errorCode());
    verifyNoInteractions(checkpoints, retrieval, dispatch);
    doThrow(new SecurityException("foreign")).when(media).requireOwnedMedia(1L, 2L);
    assertThrows(
        SecurityException.class, () -> service.search(2, 1, new Query("Orion", List.of(1L))));
    verifyNoInteractions(checkpoints, retrieval, dispatch);
  }

  @Test
  void onePreparationServesFiveSourcesWithSourceIdentityAndStableRanking() {
    linked(5);
    when(retrieval.prepareProjectQuery("Orion")).thenReturn(prepared);
    for (long id = 1; id <= 5; id++)
      when(checkpoints.loadContext(id)).thenReturn(context("Orion " + id));
    when(retrieval.searchProject(eq(prepared), anyList()))
        .thenAnswer(
            call -> {
              List<VideoChunk> chunks = call.getArgument(1);
              String text = chunks.getFirst().rawSegments().getFirst().transcript();
              return List.of(
                  new RankedEvidence(
                      new VideoEvidenceHit(0, 60000, "ASR", text, text, List.of()), .5));
            });
    var result = service.search(2, 1, new Query("Orion", List.of(5L, 4L, 3L, 2L, 1L)));
    assertEquals(5, result.sources().size());
    assertEquals(5, result.hits().size());
    assertEquals(1, result.hits().getFirst().mediaId());
    assertEquals("Orion 1", result.hits().getFirst().evidence().transcript());
    assertEquals("KEYWORD", result.sources().getFirst().method());
    verify(retrieval, times(1)).prepareProjectQuery("Orion");
    verify(dispatch, times(1)).requireAiQuota(2L);
  }

  @Test
  void unreadableAndUnparsedSourcesDoNotBlockReadySources() {
    linked(3);
    when(checkpoints.loadContext(1L)).thenReturn(context("Orion"));
    when(checkpoints.loadContext(2L))
        .thenThrow(new IllegalStateException("Do not leak provider secrets"));
    when(retrieval.prepareProjectQuery("Orion")).thenReturn(prepared);
    when(retrieval.searchProject(eq(prepared), anyList())).thenReturn(List.of());
    var result = service.search(2, 1, new Query("Orion", List.of(1L, 2L, 3L)));
    assertEquals(
        List.of("SEARCHED", "FAILED", "NOT_READY"),
        result.sources().stream().map(Source::status).toList());
    assertFalse(result.sources().get(1).message().contains("secrets"));
  }

  @Test
  void noReadySourceAvoidsPaidCallsAndDistinguishesEmptyTranscript() {
    linked(2);
    when(checkpoints.loadContext(2L)).thenReturn(context(""));
    var result = service.search(2, 1, new Query("Orion", List.of(1L, 2L)));
    assertEquals(
        List.of("NOT_READY", "EMPTY"), result.sources().stream().map(Source::status).toList());
    verifyNoInteractions(retrieval, dispatch);
  }

  @Test
  void staleChunksNeverReplaceCurrentOriginalText() {
    linked(1);
    var current = context("New Orion");
    when(checkpoints.loadContext(1L)).thenReturn(current);
    when(checkpoints.loadChunks(1L))
        .thenReturn(
            List.of(
                new VideoChunk(
                    0, 60000, "old", List.of(), context("OLD").segments(), List.of(1.0, 0.0))));
    when(retrieval.prepareProjectQuery("Orion")).thenReturn(prepared);
    when(retrieval.searchProject(eq(prepared), anyList()))
        .thenAnswer(
            call -> {
              List<VideoChunk> chunks = call.getArgument(1);
              assertEquals("New Orion", chunks.getFirst().rawSegments().getFirst().transcript());
              assertTrue(chunks.getFirst().embedding().isEmpty());
              return List.of();
            });
    service.search(2, 1, new Query("Orion", List.of(1L)));
  }

  @Test
  void repeatedSourcesRejectedRatherThanDoubleCounted() {
    assertEquals(
        ErrorCode.INVALID_ARGUMENT,
        assertThrows(
                BusinessException.class,
                () -> service.search(2, 1, new Query("Orion", List.of(1L, 1L))))
            .errorCode());
    verifyNoInteractions(retrieval, dispatch, checkpoints);
  }
}
