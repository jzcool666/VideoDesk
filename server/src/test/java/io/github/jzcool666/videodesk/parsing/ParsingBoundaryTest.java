// 用部分解析、历史片段和重新转写作为输入，核对原文、帧时间及来源版本，特别留意保存旧结果的冲突分支。
package io.github.jzcool666.videodesk.parsing;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import io.github.jzcool666.videodesk.analysis.AgentCheckpointService;
import io.github.jzcool666.videodesk.dto.TranscriptSegment;
import io.github.jzcool666.videodesk.dto.VideoContext;
import io.github.jzcool666.videodesk.infrastructure.storage.MinioUtils;
import io.github.jzcool666.videodesk.mapper.AgentCheckpointMapper;
import io.github.jzcool666.videodesk.repository.AgentCheckpointRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class ParsingBoundaryTest {
  @Test
  void partialCoverageRoundTripsWithoutChangingLegacySourceVersions() throws Exception {
    var json = new ObjectMapper();
    var legacy = source();
    var partial = new VideoContext(legacy.source(), "", legacy.segments(), false);
    assertFalse(json.writeValueAsString(legacy).contains("visualsParsed"));
    assertFalse(ParsedMedia.of(json.readValue(json.writeValueAsString(legacy), VideoContext.class)).needsVisuals());
    var restored = json.readValue(json.writeValueAsString(partial), VideoContext.class);
    assertTrue(ParsedMedia.of(restored).needsVisuals());
    assertEquals(SourceVersions.of(legacy), SourceVersions.of(partial));
    assertEquals(legacy.segments().getFirst().transcriptCues(),
        VideoContextService.retainedTranscript(ParsedMedia.of(restored)));
  }
  @Test
  void minuteFallbackDoesNotAdvertiseSentencePrecision() {
    var result =
        ParsedMediaAssembler.fromTimedCues(
            List.of(new TranscriptSegment(0, 60000, "coarse original")));
    assertEquals("coarse original", result.getFirst().transcript());
    assertTrue(result.getFirst().transcriptCues().isEmpty());
  }

  final String frame = "http://storage/media/evidence-frames/source.png";

  VideoContext source() {
    return new VideoContext(
        "source",
        "",
        List.of(
            new VideoContext.VideoSegment(
                0,
                60000,
                "old",
                List.of("OCR"),
                List.of(frame),
                List.of(new VideoContext.FrameRef(frame, 1250L)),
                List.of(new TranscriptSegment(100, 300, "old")))));
  }

  @Test
  void retranscriptionReplacesCuesAndPreservesIndependentVisualEvidence() {
    var fresh = List.of(new TranscriptSegment(1200, 3400, "new"));
    var segments = ParsedMediaAssembler.withTranscript(source().segments(), fresh);
    assertEquals("new", segments.getFirst().transcript());
    assertEquals(fresh, segments.getFirst().transcriptCues());
    assertEquals(source().segments().getFirst().frameRefs(), segments.getFirst().frameRefs());
    assertEquals(List.of("OCR"), segments.getFirst().ocrTexts());
  }

  @Test
  void retranscriptionDoesNotKeepOldSpeechInWindowsWithoutFreshSpeech() {
    var old =
        new VideoContext.VideoSegment(
            60000, 120000, "obsolete speech", List.of("screen"), List.of());
    var segments =
        ParsedMediaAssembler.withTranscript(
            List.of(old), List.of(new TranscriptSegment(1000, 2000, "new speech")));
    assertEquals("", segments.get(1).transcript());
    assertEquals(List.of("screen"), segments.get(1).ocrTexts());
  }

  @Test
  void copyingMapsBothImageAndTimestampWithoutLosingCues() {
    var storage = mock(MinioUtils.class);
    when(storage.isManagedFile(frame, "evidence-frames")).thenReturn(true);
    when(storage.copyManagedFile(frame, "evidence-frames")).thenReturn("copied.png");
    var copy = new EvidenceFrameCopier(storage).copyForTarget("target", source());
    var segment = copy.segments().getFirst();
    assertEquals(List.of("copied.png"), segment.evidenceFrames());
    assertEquals(new VideoContext.FrameRef("copied.png", 1250L), segment.frameRefs().getFirst());
    assertEquals(source().segments().getFirst().transcriptCues(), segment.transcriptCues());
    verify(storage, times(1)).copyManagedFile(frame, "evidence-frames");
  }

  @Test
  void partialCopyRemovesOnlyNewObjects() {
    var storage = mock(MinioUtils.class);
    when(storage.isManagedFile(anyString(), eq("evidence-frames"))).thenReturn(true);
    when(storage.copyManagedFile(frame, "evidence-frames")).thenReturn("new.png");
    when(storage.copyManagedFile("second", "evidence-frames"))
        .thenThrow(new IllegalStateException("failed"));
    var input =
        new VideoContext(
            "source",
            "",
            List.of(
                new VideoContext.VideoSegment(0, 60000, "", List.of(), List.of(frame, "second"))));
    assertThrows(
        IllegalStateException.class,
        () -> new EvidenceFrameCopier(storage).copyForTarget("target", input));
    verify(storage).removeFile("new.png");
    verify(storage, never()).removeFile(frame);
  }

  @Test
  void optimisticSaveRejectsOldVersionAndDoesNotWriteProjection() throws Exception {
    var db = mock(JdbcTemplate.class);
    var checkpoints = mock(AgentCheckpointService.class);
    var repository = mock(AgentCheckpointRepository.class);
    var mapper = mock(AgentCheckpointMapper.class);
    var json = new ObjectMapper();
    when(db.queryForList(anyString(), eq(Long.class), eq(7L))).thenReturn(List.of(7L));
    when(mapper.findPayloadForUpdate(7L, "media:context"))
        .thenReturn(json.writeValueAsString(source()));
    var store = new CheckpointParsedMediaStore(checkpoints, repository, mapper, json, db);
    assertEquals(ParsedMediaStore.SaveOutcome.STALE, store.save(7L, source(), "stale"));
    verifyNoInteractions(repository);
    verify(db, never()).update(anyString(), any(), any());
  }

  @Test
  void pureReadAdapterKeepsLegacySourceDigest() throws Exception {
    var json = new ObjectMapper();
    assertEquals(
        SourceVersions.digest(json.writeValueAsString(source())),
        ParsedMedia.of(source()).sourceVersion());
    assertEquals(
        SourceVersions.of(source()),
        SourceVersions.of(new VideoContext("source", "different goal", source().segments())));
  }
}
