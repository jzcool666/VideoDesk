// 报告提交、列表、详情、重试和导出的 HTTP 入口。生成期间先返回任务摘要，详细草稿在任务完成后读取。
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
@RequestMapping("/research/projects/{project}/reports")
public class ReportController {
  private final ReportService service;
  private final ReportMarkdown markdown;

  public ReportController(ReportService service, ReportMarkdown markdown) {
    this.service = service;
    this.markdown = markdown;
  }

  @GetMapping
  public Result<List<Summary>> list(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user, @PathVariable long project) {
    return Result.ok(service.list(user, project));
  }

  @PostMapping
  public ResponseEntity<Result<Summary>> submit(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @Valid @RequestBody Submit input) {
    return ResponseEntity.accepted().body(Result.ok(service.submit(user, project, input)));
  }

  @GetMapping("/{id}")
  public Result<Detail> detail(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @PathVariable long id) {
    return Result.ok(service.detail(user, project, id));
  }

  @PostMapping("/{id}/retry")
  public Result<Summary> retry(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @PathVariable long id,
      @Valid @RequestBody Retry input) {
    return Result.ok(service.retry(user, project, id, input.version()));
  }

  @GetMapping("/{id}/markdown")
  public ResponseEntity<String> export(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @PathVariable long id) {
    Detail detail = service.detail(user, project, id);
    if (!"COMPLETED".equals(detail.task().status()))
      throw new BusinessException(ErrorCode.CONFLICT, "报告尚未完成，暂不能导出");
    return ResponseEntity.ok()
        .contentType(new MediaType("text", "markdown", StandardCharsets.UTF_8))
        .header(
            HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=research-report-" + id + ".md")
        .body(markdown.render(detail));
  }
}
