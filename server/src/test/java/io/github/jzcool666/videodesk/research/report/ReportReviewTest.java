// 尝试基于旧版本编辑、引用别的报告的卡或确认草稿，看服务层如何保护修订历史和引用关系。
package io.github.jzcool666.videodesk.research.report;

import static io.github.jzcool666.videodesk.research.report.ReportModels.*;
import static io.github.jzcool666.videodesk.research.report.ReportSafetyTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.controller.ApiExceptionHandler;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.identity.AuthService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ReportReviewTest {
  final ReportRepository repo = mock(ReportRepository.class);
  final ReportReviewRepository revisions = mock(ReportReviewRepository.class);
  final ReportService reports = mock(ReportService.class);
  final ReportReviewService service =
      new ReportReviewService(repo, revisions, reports, new ReportValidator());

  Detail detail(String status) {
    return new Detail(
        new Summary(3, 1, status, 1, 2, null, LocalDateTime.now()),
        snapshot(),
        draft(List.of(7L)),
        "model",
        1,
        2);
  }

  void owned() {
    when(revisions.lockOwnedReport(2, 1, 3)).thenReturn(true);
    when(repo.detail(1, 3)).thenReturn(detail("COMPLETED"));
  }

  @Test
  void ownerRequiredBeforeReadingOrWriting() {
    assertEquals(
        ErrorCode.NOT_FOUND,
        assertThrows(
                BusinessException.class,
                () -> service.edit(2, 1, 3, new EditRevision(0L, draft(List.of(7L)), "review")))
            .errorCode());
    verifyNoInteractions(repo);
    verify(revisions, never()).append(anyLong(), anyLong(), any(), anyString(), anyString());
  }

  @Test
  void onlyCompletedReportsCanBeEdited() {
    owned();
    when(repo.detail(1, 3)).thenReturn(detail("RUNNING"));
    assertEquals(
        ErrorCode.CONFLICT,
        assertThrows(
                BusinessException.class,
                () -> service.edit(2, 1, 3, new EditRevision(0L, draft(List.of(7L)), "review")))
            .errorCode());
  }

  @Test
  void staleBaseAndForeignCitationCannotAppend() {
    owned();
    assertEquals(
        ErrorCode.INVALID_ARGUMENT,
        assertThrows(
                BusinessException.class,
                () -> service.edit(2, 1, 3, new EditRevision(0L, draft(List.of(99L)), "review")))
            .errorCode());
    when(revisions.latest(3))
        .thenReturn(new Revision(2, draft(List.of(7L)), "DRAFT", "old", LocalDateTime.now()));
    assertEquals(
        ErrorCode.CONFLICT,
        assertThrows(
                BusinessException.class,
                () -> service.edit(2, 1, 3, new EditRevision(0L, draft(List.of(7L)), "review")))
            .errorCode());
    verify(revisions, never()).append(anyLong(), anyLong(), any(), anyString(), anyString());
  }

  @Test
  void editingConfirmedContentAppendsUnconfirmedVersion() {
    owned();
    var content = draft(List.of(7L));
    when(revisions.latest(3))
        .thenReturn(new Revision(2, content, "CONFIRMED", "checked", LocalDateTime.now()));
    service.edit(2, 1, 3, new EditRevision(2L, content, "correction"));
    verify(revisions).append(3, 3, content, "DRAFT", "correction");
    verify(repo, never()).complete(any(), any());
  }

  @Test
  void confirmCopiesSavedContentAndRequiresExplicitAcknowledgement() {
    owned();
    var content = draft(List.of(7L));
    when(revisions.latest(3))
        .thenReturn(new Revision(1, content, "DRAFT", "review", LocalDateTime.now()));
    assertEquals(
        ErrorCode.INVALID_ARGUMENT,
        assertThrows(
                BusinessException.class,
                () -> service.confirm(2, 1, 3, new ConfirmRevision(1L, false, "checked")))
            .errorCode());
    service.confirm(2, 1, 3, new ConfirmRevision(1L, true, "checked"));
    verify(revisions).append(3, 2, content, "CONFIRMED", "checked");
  }

  @Test
  void revisionHtmlEscapesContentAndReportsExactStatus() {
    var hostile =
        new Draft(
            "<script>x</script>",
            List.of(
                new Section(
                    "<img src=x>", List.of(new Claim("<a href=evil>link</a>", List.of(7L))))),
            List.of("<iframe>"));
    var revision =
        new Revision(4, hostile, "CONFIRMED", "<script>note</script>", LocalDateTime.now());
    var html = new ReportHtml().render(detail("COMPLETED"), revision);
    assertFalse(html.contains("<script>"));
    assertFalse(html.contains("<img src"));
    assertTrue(html.contains("href=\"#evidence-7\""));
    assertTrue(html.contains("人工修订版本 4"));
    assertTrue(html.contains("账户所有者已标记核验"));
    assertTrue(html.contains("Content-Security-Policy"));
    var md = new ReportMarkdown().render(detail("COMPLETED"), revision);
    assertTrue(md.contains("人工修订版本 4"));
    assertFalse(md.contains("<script>"));
  }

  @Test
  void strictIdsRejectFractionalCitationAndRevision() {
    var json = new ObjectMapper();
    assertThrows(
        Exception.class,
        () -> json.readValue("{\"text\":\"x\",\"evidenceIds\":[7.9]}", Claim.class));
    assertThrows(
        Exception.class,
        () ->
            json.readValue(
                "{\"baseRevision\":1.5,\"checked\":true,\"note\":\"x\"}", ConfirmRevision.class));
  }

  @Test
  void httpBoundaryRequiresVersionNoteAndAcknowledgement() throws Exception {
    var controller =
        new ReportReviewController(service, reports, new ReportMarkdown(), new ReportHtml());
    var mvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new ApiExceptionHandler())
            .build();
    for (String body :
        List.of(
            "{}",
            "{\"baseRevision\":1,\"checked\":false,\"note\":\"checked\"}",
            "{\"baseRevision\":1,\"checked\":true,\"note\":\" \"}"))
      mvc.perform(
              post("/research/projects/1/reports/3/confirm")
                  .requestAttr(AuthService.REQUEST_USER_ID, 2L)
                  .contentType("application/json")
                  .content(body))
          .andExpect(status().isBadRequest());
    verifyNoInteractions(revisions);
  }
}
