// 提交报告时锁定所选证据，核实版本与人工确认标记，把项目问题和证据冻结到快照。Worker 稍后用这份快照起草。
package io.github.jzcool666.videodesk.research.report;

import static io.github.jzcool666.videodesk.research.report.ReportModels.*;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.research.ResearchService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportService {
  private final ResearchService research;
  private final ReportRepository reports;
  private final ReportReviewRepository revisions;

  public ReportService(
      ResearchService research, ReportRepository reports, ReportReviewRepository revisions) {
    this.research = research;
    this.reports = reports;
    this.revisions = revisions;
  }

  @Transactional
  public Summary submit(long user, long project, Submit request) {
    var owned = reports.lockProject(project, user);
    if (owned == null) throw new BusinessException(ErrorCode.NOT_FOUND, "研究项目不存在");
    // 先按卡片 ID 排序，同一批卡即使在界面上勾选顺序不同，后面计算出的证据引用摘要也一致。
    var refs = request.evidence().stream().sorted(Comparator.comparing(EvidenceRef::id)).toList();
    if (refs.stream().map(EvidenceRef::id).distinct().count() != refs.size())
      throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "不能重复选择同一证据卡");
    String hash = digest(reports.write(refs));
    var previous = reports.existing(project, request.requestKey(), hash);
    if (previous != null) return previous;
    if (reports.active(project) >= 2)
      throw new BusinessException(ErrorCode.CONFLICT, "项目已有两份报告待处理，请等待完成");
    // 提交时逐张锁定证据并核对人工确认标记和版本。把此时的原话、批注等存成快照，后台生成报告时就有固定的引用依据。
    List<FrozenEvidence> frozen = new ArrayList<>();
    int length = 0;
    for (var ref : refs) {
      var evidence = reports.lockEvidence(project, ref.id());
      if (evidence == null
          || !evidence.card().confirmed()
          || evidence.card().version() != ref.version())
        throw new BusinessException(ErrorCode.CONFLICT, "证据已变化或尚未确认，请刷新后重新选择");
      length += evidence.card().quote().length() + evidence.card().note().length();
      frozen.add(evidence);
    }
    if (length > 40000) throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "所选证据过长，请缩小范围");
    return reports.insert(
        project,
        request,
        hash,
        new Snapshot(1, owned.name(), owned.question(), List.copyOf(frozen)));
  }

  public List<Summary> list(long user, long project) {
    research.requireProject(user, project);
    return reports.list(project);
  }

  public Detail detail(long user, long project, long id) {
    research.requireProject(user, project);
    var detail = reports.detail(project, id);
    if (detail == null) throw new BusinessException(ErrorCode.NOT_FOUND, "报告不存在");
    return detail.withReview(revisions.latest(id));
  }

  @Transactional
  public Summary retry(long user, long project, long id, long version) {
    if (reports.lockProject(project, user) == null)
      throw new BusinessException(ErrorCode.NOT_FOUND, "研究项目不存在");
    if (reports.active(project) >= 2)
      throw new BusinessException(ErrorCode.CONFLICT, "项目已有两份报告待处理");
    if (!reports.retry(project, id, version))
      throw new BusinessException(ErrorCode.CONFLICT, "报告状态已变化，请刷新后重试");
    return reports.summary(project, id);
  }

  private String digest(String value) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
