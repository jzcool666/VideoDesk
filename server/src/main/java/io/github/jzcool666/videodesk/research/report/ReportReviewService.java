// 人工保存时核对编辑所基于的版本，再校验论点的证据引用。确认同样追加新版本，先前编辑内容可回溯。
package io.github.jzcool666.videodesk.research.report;

import static io.github.jzcool666.videodesk.research.report.ReportModels.*;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.exception.BusinessException;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportReviewService {
  private final ReportRepository reports;
  private final ReportReviewRepository revisions;
  private final ReportService service;
  private final ReportValidator validator;

  public ReportReviewService(
      ReportRepository reports,
      ReportReviewRepository revisions,
      ReportService service,
      ReportValidator validator) {
    this.reports = reports;
    this.revisions = revisions;
    this.service = service;
    this.validator = validator;
  }

  public List<RevisionSummary> list(long user, long project, long report) {
    service.detail(user, project, report);
    return revisions.list(report);
  }

  public Revision get(long user, long project, long report, long number) {
    service.detail(user, project, report);
    var revision = revisions.get(report, number);
    if (revision == null) throw new BusinessException(ErrorCode.NOT_FOUND, "修订版本不存在");
    return revision;
  }

  @Transactional
  public Revision edit(long user, long project, long report, EditRevision input) {
    var detail = lock(user, project, report, input.baseRevision());
    try {
      validator.validate(detail.snapshot(), input.content());
    } catch (IllegalArgumentException e) {
      throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "修订内容无效：每条结论须引用本报告的冻结证据，并保留非空标题和章节");
    }
    return revisions.append(
        report, input.baseRevision() + 1, input.content(), "DRAFT", input.note().strip());
  }

  @Transactional
  public Revision confirm(long user, long project, long report, ConfirmRevision input) {
    lock(user, project, report, input.baseRevision());
    var current = revisions.latest(report);
    if (current == null || !Boolean.TRUE.equals(input.checked()))
      throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "请先保存修订版本并明确勾选核验声明");
    if ("CONFIRMED".equals(current.status()))
      throw new BusinessException(ErrorCode.CONFLICT, "该版本已经确认，请刷新查看");
    return revisions.append(
        report, current.number() + 1, current.content(), "CONFIRMED", input.note().strip());
  }

  private Detail lock(long user, long project, long report, long base) {
    if (!revisions.lockOwnedReport(user, project, report))
      throw new BusinessException(ErrorCode.NOT_FOUND, "报告不存在");
    var detail = reports.detail(project, report);
    if (!"COMPLETED".equals(detail.task().status()) || detail.result() == null)
      throw new BusinessException(ErrorCode.CONFLICT, "报告尚未生成，不能修订或确认");
    var current = revisions.latest(report);
    // 首次人工修订以 0 为起点。已有修订时只接受基于最新版的保存，防止另一个页面刚改过的稿子被覆盖。
    if ((current == null ? 0 : current.number()) != base)
      throw new BusinessException(ErrorCode.CONFLICT, "报告已在另一页面更新。本地编辑保留，请查看最新版本后重新核对");
    return detail;
  }
}
