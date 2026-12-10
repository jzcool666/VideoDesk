// 修订采用追加记录。latest 读取当前版本，get 按版本号取历史内容，append 在保存或确认时新增一条记录。
package io.github.jzcool666.videodesk.research.report;

import static io.github.jzcool666.videodesk.research.report.ReportModels.*;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ReportReviewRepository {
  private final JdbcTemplate db;
  private final ReportRepository reports;

  public ReportReviewRepository(JdbcTemplate db, ReportRepository reports) {
    this.db = db;
    this.reports = reports;
  }

  // Every writer takes the same parent row lock before reading the latest revision.
  public boolean lockOwnedReport(long user, long project, long report) {
    return !db.queryForList(
            "SELECT r.id FROM research_reports r JOIN research_projects p ON p.id=r.project_id"
                + " WHERE r.id=? AND r.project_id=? AND p.owner_id=? FOR UPDATE",
            Long.class,
            report,
            project,
            user)
        .isEmpty();
  }

  public Revision latest(long report) {
    var rows =
        db.query(
            "SELECT * FROM research_report_revisions WHERE report_id=? ORDER BY revision_no DESC"
                + " LIMIT 1",
            (r, n) ->
                new Revision(
                    r.getLong("revision_no"),
                    reports.read(r.getString("content_json"), Draft.class),
                    r.getString("review_status"),
                    r.getString("change_note"),
                    r.getTimestamp("created_at").toLocalDateTime()),
            report);
    return rows.isEmpty() ? null : rows.getFirst();
  }

  public Revision get(long report, long number) {
    var rows =
        db.query(
            "SELECT * FROM research_report_revisions WHERE report_id=? AND revision_no=?",
            (r, n) ->
                new Revision(
                    r.getLong("revision_no"),
                    reports.read(r.getString("content_json"), Draft.class),
                    r.getString("review_status"),
                    r.getString("change_note"),
                    r.getTimestamp("created_at").toLocalDateTime()),
            report,
            number);
    return rows.isEmpty() ? null : rows.getFirst();
  }

  public List<RevisionSummary> list(long report) {
    return db.query(
        "SELECT revision_no,review_status,change_note,created_at FROM research_report_revisions"
            + " WHERE report_id=? ORDER BY revision_no DESC",
        (r, n) ->
            new RevisionSummary(
                r.getLong(1), r.getString(2), r.getString(3), r.getTimestamp(4).toLocalDateTime()),
        report);
  }

  public Revision append(long report, long number, Draft content, String status, String note) {
    db.update(
        "INSERT INTO research_report_revisions"
            + "(report_id,revision_no,content_json,review_status,change_note) VALUES(?,?,?,?,?)",
        report,
        number,
        reports.write(content),
        status,
        note);
    return get(report, number);
  }
}
