// 用冻结证据构造草稿，再替换为空引用或陌生卡号。顺着断言看无效输出在哪一步被挡住。
package io.github.jzcool666.videodesk.research.report;

import static io.github.jzcool666.videodesk.research.report.ReportModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.research.ResearchModels.Evidence;
import io.github.jzcool666.videodesk.research.ResearchModels.Project;
import io.github.jzcool666.videodesk.research.ResearchService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReportSafetyTest {
  static Evidence card(boolean confirmed, long version) {
    return new Evidence(
        7,
        1,
        3,
        60000,
        120000,
        "ASR",
        "Original quote",
        "abc",
        "Interpretation",
        "tag",
        confirmed,
        version,
        LocalDateTime.now());
  }

  static Snapshot snapshot() {
    return new Snapshot(
        1, "Project", "Question", List.of(new FrozenEvidence(card(true, 2), "clip.mp4")));
  }

  static Draft draft(List<Long> ids) {
    return new Draft(
        "Title",
        List.of(new Section("Findings", List.of(new Claim("Supported statement", ids)))),
        List.of("Requires review"));
  }

  @Test
  void knownCitationIsValid() {
    assertDoesNotThrow(() -> new ReportValidator().validate(snapshot(), draft(List.of(7L))));
  }
  @Test void subtitleRevisionIsFrozenAndIncludedInBothExportFormats() {
    var original=card(true,2);
    var subtitle=new Evidence(original.id(),original.projectId(),original.mediaId(),1250,3750,"SUBTITLE","字幕原文",original.quoteHash(),"", "",true,2,original.createdAt(),"3:"+"a".repeat(64));
    var frozen=new Snapshot(1,"Project","Question",List.of(new FrozenEvidence(subtitle,"clip.mp4")));
    var detail=new Detail(new Summary(1,1,"COMPLETED",1,2,null,LocalDateTime.now()),frozen,draft(List.of(7L)),"model",1,1);
    assertTrue(new ReportMarkdown().render(detail).contains("字幕版本 3:"));
    assertTrue(new ReportHtml().render(detail,null).contains("字幕版本 3:"));
  }

  @Test
  void unknownCitationCannotBePublished() {
    assertThrows(
        IllegalArgumentException.class,
        () -> new ReportValidator().validate(snapshot(), draft(List.of(99L))));
  }

  @Test
  void uncitedConclusionCannotBePublished() {
    assertThrows(
        IllegalArgumentException.class,
        () -> new ReportValidator().validate(snapshot(), draft(List.of())));
  }

  @Test
  void duplicateCitationsAndMissingSectionsAreRejected() {
    assertThrows(
        IllegalArgumentException.class,
        () -> new ReportValidator().validate(snapshot(), draft(List.of(7L, 7L))));
    assertThrows(
        IllegalArgumentException.class,
        () -> new ReportValidator().validate(snapshot(), new Draft("Title", List.of(), List.of())));
  }

  @Test
  void markdownEscapesModelMarkupButRetainsControlledReferences() {
    Draft hostile =
        new Draft(
            "<script>alert(1)</script>",
            List.of(
                new Section(
                    "Findings",
                    List.of(new Claim("[external](https://example.com)", List.of(7L))))),
            List.of("Review"));
    Detail detail =
        new Detail(
            new Summary(1, 1, "COMPLETED", 1, 2, null, LocalDateTime.now()),
            snapshot(),
            hostile,
            "model",
            1,
            2);
    String text = new ReportMarkdown().render(detail);
    assertFalse(text.contains("<script>"));
    assertTrue(text.contains("\\[external\\]"));
    assertTrue(text.contains("[证据 #7](#evidence-7)"));
    assertTrue(text.contains("版本 2"));
  }

  @Test
  void workerRejectsInvalidOutputInsteadOfPersistingResult() {
    ReportRepository repo = mock(ReportRepository.class);
    ReportModel model = mock(ReportModel.class);
    Job job = new Job(1, "lease", "json", 1);
    when(repo.read("json", Snapshot.class)).thenReturn(snapshot());
    when(model.generate(any())).thenReturn(new Generated(draft(List.of(99L)), "model", 1, 2));
    ReportWorker worker = new ReportWorker(repo, model, new ReportValidator(), false);
    try {
      worker.process(job);
      verify(repo, never()).complete(any(), any());
      verify(repo).fail(eq(job), anyString(), eq(false));
    } finally {
      worker.close();
    }
  }

  @Test
  void transientFailureIsRetriedButUnauthorizedFailureIsTerminal() {
    ReportRepository repo = mock(ReportRepository.class);
    ReportModel model = mock(ReportModel.class);
    Job job = new Job(1, "lease", "json", 1);
    when(repo.read("json", Snapshot.class)).thenReturn(snapshot());
    ReportWorker worker = new ReportWorker(repo, model, new ReportValidator(), false);
    try {
      when(model.generate(any())).thenThrow(new ReportModel.Failure("temporary", true));
      worker.process(job);
      verify(repo).fail(job, "temporary", true);
      doThrow(new ReportModel.Failure("HTTP 401", false)).when(model).generate(any());
      worker.process(job);
      verify(repo).fail(job, "HTTP 401", false);
    } finally {
      worker.close();
    }
  }

  @Test
  void replayReturnsTaskBeforeReadingChangedEvidence() {
    ReportRepository repo = mock(ReportRepository.class);
    ReportService service =
        new ReportService(mock(ResearchService.class), repo, mock(ReportReviewRepository.class));
    var p = new Project(1, 2, "P", "Q", LocalDateTime.now());
    var summary = new Summary(4, 1, "COMPLETED", 1, 2, null, LocalDateTime.now());
    when(repo.lockProject(1, 2)).thenReturn(p);
    when(repo.write(any())).thenReturn("refs");
    when(repo.existing(eq(1L), anyString(), anyString())).thenReturn(summary);
    assertSame(
        summary,
        service.submit(2, 1, new Submit("unique-request-key", List.of(new EvidenceRef(7L, 2L)))));
    verify(repo, never()).lockEvidence(anyLong(), anyLong());
    verify(repo, never()).insert(anyLong(), any(), anyString(), any());
  }

  @Test
  void unconfirmedOrStaleEvidenceNeverCreatesTask() {
    ReportRepository repo = mock(ReportRepository.class);
    ReportService service =
        new ReportService(mock(ResearchService.class), repo, mock(ReportReviewRepository.class));
    when(repo.lockProject(1, 2)).thenReturn(new Project(1, 2, "P", "Q", LocalDateTime.now()));
    when(repo.write(any())).thenReturn("refs");
    when(repo.lockEvidence(1, 7)).thenReturn(new FrozenEvidence(card(false, 2), "clip"));
    Submit input = new Submit("unique-request-key", List.of(new EvidenceRef(7L, 2L)));
    assertEquals(
        ErrorCode.CONFLICT,
        assertThrows(BusinessException.class, () -> service.submit(2, 1, input)).errorCode());
    when(repo.lockEvidence(1, 7)).thenReturn(new FrozenEvidence(card(true, 3), "clip"));
    assertEquals(
        ErrorCode.CONFLICT,
        assertThrows(BusinessException.class, () -> service.submit(2, 1, input)).errorCode());
    verify(repo, never()).insert(anyLong(), any(), anyString(), any());
  }

  @Test
  void foreignOwnerCannotCreateReport() {
    ReportRepository repo = mock(ReportRepository.class);
    ReportService service =
        new ReportService(mock(ResearchService.class), repo, mock(ReportReviewRepository.class));
    assertEquals(
        ErrorCode.NOT_FOUND,
        assertThrows(
                BusinessException.class,
                () ->
                    service.submit(
                        2, 1, new Submit("unique-request-key", List.of(new EvidenceRef(7L, 2L)))))
            .errorCode());
    verify(repo, never()).lockEvidence(anyLong(), anyLong());
  }
}
