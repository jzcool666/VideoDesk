// 对照有向量、只有关键词和只有画面文字的片段，观察哪些命中会进入结果以及原话怎样保留。
package io.github.jzcool666.videodesk.retrieval;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.jzcool666.videodesk.analysis.AgentTelemetry;
import io.github.jzcool666.videodesk.dto.VideoChunk;
import io.github.jzcool666.videodesk.dto.VideoContext;
import io.github.jzcool666.videodesk.dto.VideoRetrievalIntent;
import io.github.jzcool666.videodesk.infrastructure.model.DeepSeekUtils;
import io.github.jzcool666.videodesk.infrastructure.model.EmbeddingUtils;
import io.github.jzcool666.videodesk.infrastructure.retrieval.QdrantVectorStore;
import java.util.*;
import org.junit.jupiter.api.Test;

class ProjectRetrievalTest {
  final DeepSeekUtils llm = mock(DeepSeekUtils.class);
  final EmbeddingUtils embedding = mock(EmbeddingUtils.class);
  final QdrantVectorStore vectors = mock(QdrantVectorStore.class);
  final VideoEvidenceRetrievalService retrieval =
      new VideoEvidenceRetrievalService(llm, embedding, mock(AgentTelemetry.class), mock(io.github.jzcool666.videodesk.retrieval.MediaIndexService.class));
  final VideoRetrievalIntent intent =
      new VideoRetrievalIntent("Orion", List.of("Orion"), List.of("ORION"));

  VideoContext.VideoSegment segment(long start, String text, List<String> ocr) {
    return new VideoContext.VideoSegment(start, start + 1000, text, ocr, List.of());
  }

  VideoChunk chunk(VideoContext.VideoSegment... segments) {
    return new VideoChunk(0, 300000, "", List.of(), List.of(segments), List.of());
  }

  @Test
  void projectPreparationHasOneLogicalAttemptAndNoVectorStoreRoundtrip() {
    when(llm.planProjectRetrieval("Where is Orion?")).thenReturn(intent);
    when(embedding.embed("Orion")).thenReturn(List.of(1.0, 0.0));
    var prepared = retrieval.prepareProjectQuery("Where is Orion?");
    for (int i = 0; i < 5; i++)
      retrieval.searchProject(prepared, List.of(chunk(segment(0, "Orion", List.of()))));
    verify(llm, times(1)).planProjectRetrieval("Where is Orion?");
    verify(embedding, times(1)).embed("Orion");
    verifyNoInteractions(vectors);
  }

  @Test
  void unavailablePlannerAndEmbeddingReturnExplicitKeywordFallback() {
    when(llm.planProjectRetrieval("Orion")).thenThrow(new IllegalStateException("unavailable"));
    when(embedding.embed("Orion")).thenThrow(new IllegalStateException("unavailable"));
    var prepared = retrieval.prepareProjectQuery("Orion");
    assertTrue(prepared.intentFallback());
    assertTrue(prepared.embeddingFallback());
    assertFalse(
        retrieval
            .searchProject(prepared, List.of(chunk(segment(0, "Orion spacecraft", List.of()))))
            .isEmpty());
  }

  @Test
  void keywordModeDoesNotReturnNonmatchingNeighboursOrZeroScoreNoise() {
    var prepared = new VideoEvidenceRetrievalService.PreparedQuery(intent, List.of(), false, true);
    var results =
        retrieval.searchProject(
            prepared,
            List.of(
                chunk(
                    segment(0, "Orion spacecraft", List.of()),
                    segment(1000, "No relevant match", List.of()))));
    assertEquals(1, results.size());
    assertEquals(0, results.getFirst().evidence().startMs());
    assertTrue(
        retrieval
            .searchProject(prepared, List.of(chunk(segment(0, "noise", List.of()))))
            .isEmpty());
  }

  @Test
  void ocrOnlyEvidenceAndDuplicateRangesAreSupportedWithThreeHitCap() {
    var prepared = new VideoEvidenceRetrievalService.PreparedQuery(intent, List.of(), false, true);
    var first = segment(0, "", List.of("ORION"));
    var results =
        retrieval.searchProject(
            prepared,
            List.of(
                chunk(
                    first,
                    first,
                    segment(1000, "Orion", List.of()),
                    segment(2000, "Orion", List.of()),
                    segment(3000, "Orion", List.of()))));
    assertEquals(3, results.size());
    assertEquals(
        "OCR",
        retrieval.searchProject(prepared, List.of(chunk(first))).getFirst().evidence().source());
    assertEquals(3, results.stream().map(r -> r.evidence().startMs()).distinct().count());
  }

  @Test
  void savedVectorsRankSemanticMatchesWithoutRewritingSourceText() {
    var prepared =
        new VideoEvidenceRetrievalService.PreparedQuery(intent, List.of(1.0, 0.0), false, false);
    var original = segment(0, "Spacecraft capsule", List.of());
    var high = new VideoChunk(0, 1000, "", List.of(), List.of(original), List.of(1.0, 0.0));
    var low =
        new VideoChunk(
            1000,
            2000,
            "",
            List.of(),
            List.of(segment(1000, "Other", List.of())),
            List.of(0.0, 1.0));
    var results = retrieval.searchProject(prepared, List.of(low, high));
    assertEquals("Spacecraft capsule", results.getFirst().evidence().transcript());
    assertTrue(results.getFirst().score() > 0);
  }
}
