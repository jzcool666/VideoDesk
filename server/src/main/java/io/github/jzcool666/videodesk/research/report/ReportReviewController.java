// 人工编辑、确认和导出修订稿的入口。原始报告和指定修订版有各自的读取方式，方便回溯。
package io.github.jzcool666.videodesk.research.report;

import static io.github.jzcool666.videodesk.research.report.ReportModels.*;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.common.Result;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.identity.AuthService;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/research/projects/{project}/reports/{report}")
public class ReportReviewController {
  private final ReportReviewService reviews;
  private final ReportService reports;
  private final ReportMarkdown markdown;
  private final ReportHtml html;

  public ReportReviewController(
      ReportReviewService reviews,
      ReportService reports,
      ReportMarkdown markdown,
      ReportHtml html) {
    this.reviews = reviews;
    this.reports = reports;
    this.markdown = markdown;
    this.html = html;
  }

  @GetMapping("/revisions")
  public Result<List<RevisionSummary>> list(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @PathVariable long report) {
    return Result.ok(reviews.list(user, project, report));
  }

  @GetMapping("/revisions/{number}")
  public Result<Revision> get(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @PathVariable long report,
      @PathVariable long number) {
    return Result.ok(reviews.get(user, project, report, number));
  }

  @PostMapping("/revisions")
  public Result<Revision> edit(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @PathVariable long report,
      @Valid @RequestBody EditRevision input) {
    return Result.ok(reviews.edit(user, project, report, input));
  }

  @PostMapping("/confirm")
  public Result<Revision> confirm(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @PathVariable long report,
      @Valid @RequestBody ConfirmRevision input) {
    return Result.ok(reviews.confirm(user, project, report, input));
  }

  @GetMapping("/revisions/{number}/markdown")
  public ResponseEntity<String> markdown(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @PathVariable long report,
      @PathVariable long number) {
    var revision = reviews.get(user, project, report, number);
    return document(
        report,
        "r" + number + ".md",
        "markdown",
        markdown.render(reports.detail(user, project, report), revision));
  }

  @GetMapping("/revisions/{number}/html")
  public ResponseEntity<String> html(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @PathVariable long report,
      @PathVariable long number) {
    var revision = reviews.get(user, project, report, number);
    return document(
        report,
        "r" + number + ".html",
        "html",
        html.render(reports.detail(user, project, report), revision));
  }

  @GetMapping("/html")
  public ResponseEntity<String> originalHtml(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @PathVariable long report) {
    var detail = reports.detail(user, project, report);
    if (!"COMPLETED".equals(detail.task().status()))
      throw new BusinessException(ErrorCode.CONFLICT, "报告尚未完成，暂不能导出");
    return document(report, "ai.html", "html", html.render(detail, null));
  }

  private ResponseEntity<String> document(long report, String suffix, String subtype, String text) {
    return ResponseEntity.ok()
        .contentType(new MediaType("text", subtype, StandardCharsets.UTF_8))
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            "attachment; filename=research-report-" + report + "-" + suffix)
        .header("X-Content-Type-Options", "nosniff")
        .body(text);
  }
}
