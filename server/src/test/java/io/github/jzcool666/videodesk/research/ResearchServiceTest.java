// 模拟伪造引文、结束时间变化和版本冲突。读 verify 断言可看到校验失败时哪些数据库操作不会发生。
package io.github.jzcool666.videodesk.research;

import static io.github.jzcool666.videodesk.research.ResearchModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import io.github.jzcool666.videodesk.analysis.AgentCheckpointService;
import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.dto.VideoContext;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.media.MediaService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class ResearchServiceTest {
  ResearchRepository repository = mock(ResearchRepository.class);
  MediaService media = mock(MediaService.class);
  AgentCheckpointService checkpoints = mock(AgentCheckpointService.class);
  ResearchService service = new ResearchService(repository, media,
      id -> io.github.jzcool666.videodesk.parsing.ParsedMedia.of(checkpoints.loadContext(id)),
      org.mockito.Mockito.mock(io.github.jzcool666.videodesk.reading.SubtitleService.class));
  Evidence card =
      new Evidence(
          9,
          1,
          3,
          60000,
          120000,
          "ASR",
          "Orion vehicle",
          "hash",
          "",
          "",
          false,
          0,
          LocalDateTime.now());
  AdoptEvidence input = new AdoptEvidence(3L, 60000, 120000, "ASR", "Orion vehicle");
  @Test void realSentenceRangesCanBeAdoptedWithoutClaimingTheWholeMinute(){
    var cue=new io.github.jzcool666.videodesk.dto.TranscriptSegment(65000,68000,"Orion vehicle");
    when(checkpoints.loadContext(3L)).thenReturn(new VideoContext("source","",List.of(new VideoContext.VideoSegment(60000,120000,"Orion vehicle",List.of(),List.of(),List.of(),List.of(cue)))));
    var request=new AdoptEvidence(3L,65000,68000,"ASR","Orion vehicle");
    var exact=new Evidence(9,1,3,65000,68000,"ASR","Orion vehicle","hash","","",false,0,LocalDateTime.now());
    when(repository.insert(eq(1L),eq(request),anyString())).thenReturn(exact);
    assertEquals(65000,service.adopt(7,1,request).startMs());
  }
  @Test void reusedQuoteCannotSilentlyReturnADifferentEndingTime(){
    var exact=new AdoptEvidence(3L,60000,120000,"ASR","Orion vehicle");
    var other=new Evidence(9,1,3,60000,119000,"ASR","Orion vehicle","hash","","",false,0,LocalDateTime.now());
    when(repository.insert(eq(1L),eq(exact),anyString())).thenReturn(other);
    assertThrows(BusinessException.class,()->service.adopt(7,1,exact));
  }

  @BeforeEach
  void setup() {
    when(repository.ownedProject(1, 7))
        .thenReturn(new Project(1, 7, "NASA", "What is Orion?", LocalDateTime.now()));
    when(repository.linked(1, 3)).thenReturn(true);
    when(checkpoints.loadContext(3L))
        .thenReturn(
            new VideoContext(
                "source",
                "",
                List.of(
                    new VideoContext.VideoSegment(
                        60000,
                        120000,
                        "It's the Orion vehicle right here",
                        List.of("ORION"),
                        List.of()))));
  }

  @Test
  void wrongOwnerCannotReadOrMutateEvidence() {
    assertEquals(
        ErrorCode.NOT_FOUND,
        assertThrows(BusinessException.class, () -> service.adopt(8, 1, input)).errorCode());
    verifyNoInteractions(media, checkpoints);
    verify(repository, never()).insert(anyLong(), any(), anyString());
  }

  @Test
  void inventedQuoteAndForgedRangeAreRejected() {
    assertThrows(
        BusinessException.class,
        () ->
            service.adopt(
                7, 1, new AdoptEvidence(3L, 60000, 120000, "ASR", "Already landed on Mars")));
    assertThrows(
        BusinessException.class,
        () -> service.adopt(7, 1, new AdoptEvidence(3L, 60001, 120000, "ASR", "Orion vehicle")));
    assertThrows(
        BusinessException.class,
        () -> service.adopt(7, 1, new AdoptEvidence(3L, 60000, 120000, "OCR", "Orion vehicle")));
    verify(repository, never()).insert(anyLong(), any(), anyString());
  }

  @Test
  void unlinkedMediaCannotSupplyEvidence() {
    when(repository.linked(1, 3)).thenReturn(false);
    assertEquals(
        ErrorCode.CONFLICT,
        assertThrows(BusinessException.class, () -> service.adopt(7, 1, input)).errorCode());
    verifyNoInteractions(checkpoints);
  }

  @Test
  void rawQuoteIsHashedAndPersistedOnlyAfterValidation() {
    when(repository.insert(eq(1L), eq(input), matches("[a-f0-9]{64}"))).thenReturn(card);
    assertSame(card, service.adopt(7, 1, input));
    verify(media).requireOwnedMedia(3L, 7L);
  }

  @Test
  void foreignVideoCannotExposeCheckpointText() {
    doThrow(new SecurityException("not owned")).when(media).requireOwnedMedia(3L, 7L);
    assertThrows(SecurityException.class, () -> service.adopt(7, 1, input));
    verifyNoInteractions(checkpoints);
    verify(repository, never()).insert(anyLong(), any(), anyString());
  }

  @Test
  void staleEditIsConflictAndNeverOverwritesQuote() {
    when(repository.card(1, 9)).thenReturn(card);
    EditEvidence edit = new EditEvidence("note", "tag", true, 0L);
    when(repository.edit(1, 9, edit)).thenReturn(false);
    assertEquals(
        ErrorCode.CONFLICT,
        assertThrows(BusinessException.class, () -> service.edit(7, 1, 9, edit)).errorCode());
  }

  @Test
  void referencedVideoCannotBeUnlinked() {
    doThrow(new DataIntegrityViolationException("reference")).when(repository).unlink(1, 3);
    assertEquals(
        ErrorCode.CONFLICT,
        assertThrows(BusinessException.class, () -> service.unlink(7, 1, 3)).errorCode());
  }
}
