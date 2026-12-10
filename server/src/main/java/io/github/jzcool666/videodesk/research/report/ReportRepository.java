// 任务和快照写进数据库后，Worker 通过 claim 取得工作。注意领取、完成和失败更新各自要求的状态条件。
package io.github.jzcool666.videodesk.research.report;

import static io.github.jzcool666.videodesk.research.report.ReportModels.*;

import io.github.jzcool666.videodesk.research.ResearchModels.Evidence;
import io.github.jzcool666.videodesk.research.ResearchModels.Project;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class ReportRepository {
  private final JdbcTemplate db;
  private final ObjectMapper json;

  public ReportRepository(JdbcTemplate db, ObjectMapper json) {
    this.db = db;
    this.json = json;
  }

  private static final RowMapper<Summary> SUMMARY =
      (r, n) ->
          new Summary(
              r.getLong("id"),
              r.getLong("project_id"),
              r.getString("status"),
              r.getInt("attempt_count"),
              r.getLong("version"),
              r.getString("error_message"),
              r.getTimestamp("created_at").toLocalDateTime());

  public Project lockProject(long project, long user) {
    return db
        .query(
            "SELECT * FROM research_projects WHERE id=? AND owner_id=? FOR UPDATE",
            (r, n) ->
                new Project(
                    r.getLong("id"),
                    r.getLong("owner_id"),
                    r.getString("name"),
                    r.getString("question"),
                    r.getTimestamp("created_at").toLocalDateTime()),
            project,
            user)
        .stream()
        .findFirst()
        .orElse(null);
  }

  public FrozenEvidence lockEvidence(long project, long card) {
    return db
        .query(
            "SELECT e.*,COALESCE(NULLIF(m.display_name,''),m.filename) AS filename FROM research_evidence e JOIN media_files m ON m.id=e.media_id"
                + " WHERE e.project_id=? AND e.id=? FOR UPDATE",
            (r, n) ->
                new FrozenEvidence(
                    new Evidence(
                        r.getLong("id"),
                        r.getLong("project_id"),
                        r.getLong("media_id"),
                        r.getLong("start_ms"),
                        r.getLong("end_ms"),
                        r.getString("source_type"),
                        r.getString("quote_text"),
                        r.getString("quote_hash"),
                        r.getString("note"),
                        r.getString("tag"),
                        r.getBoolean("confirmed"),
                        r.getLong("version"),
                        r.getTimestamp("created_at").toLocalDateTime(),r.getString("source_version")),
                    r.getString("filename")),
            project,
            card)
        .stream()
        .findFirst()
        .orElse(null);
  }

  // 同一个提交标识再次出现时，比对所选证据的摘要。用户换过证据再提交，应当视作不同的请求。
  public Summary existing(long project, String key, String hash) {
    var rows =
        db.query(
            "SELECT * FROM research_reports WHERE project_id=? AND request_key=?",
            (r, n) -> {
              if (!hash.equals(r.getString("request_hash")))
                throw new io.github.jzcool666.videodesk.exception.BusinessException(
                    io.github.jzcool666.videodesk.common.ErrorCode.CONFLICT, "提交标识已用于另一份报告，请重新提交");
              return SUMMARY.mapRow(r, n);
            },
            project,
            key);
    return rows.isEmpty() ? null : rows.getFirst();
  }

  public long active(long project) {
    return db.queryForObject(
        "SELECT COUNT(*) FROM research_reports WHERE project_id=? AND status IN"
            + " ('QUEUED','RUNNING')",
        Long.class,
        project);
  }

  public Summary insert(long project, Submit request, String hash, Snapshot snapshot) {
    GeneratedKeyHolder keys = new GeneratedKeyHolder();
    String serialized = write(snapshot);
    db.update(
        c -> {
          var s =
              c.prepareStatement(
                  "INSERT INTO research_reports(project_id,request_key,request_hash,snapshot_json)"
                      + " VALUES(?,?,?,?)",
                  Statement.RETURN_GENERATED_KEYS);
          s.setLong(1, project);
          s.setString(2, request.requestKey());
          s.setString(3, hash);
          s.setString(4, serialized);
          return s;
        },
        keys);
    long id = keys.getKey().longValue();
    snapshot.evidence().stream()
        .map(e -> e.card().mediaId())
        .distinct()
        .forEach(
            media ->
                db.update(
                    "INSERT INTO research_report_media(report_id,media_id) VALUES(?,?)",
                    id,
                    media));
    return summary(project, id);
  }

  public List<Summary> list(long project) {
    return db.query(
        "SELECT * FROM research_reports WHERE project_id=? ORDER BY id DESC LIMIT 100",
        SUMMARY,
        project);
  }

  public Summary summary(long project, long id) {
    return db
        .query("SELECT * FROM research_reports WHERE project_id=? AND id=?", SUMMARY, project, id)
        .stream()
        .findFirst()
        .orElse(null);
  }

  public Detail detail(long project, long id) {
    return db
        .query(
            "SELECT * FROM research_reports WHERE project_id=? AND id=?",
            (r, n) ->
                new Detail(
                    SUMMARY.mapRow(r, n),
                    read(r.getString("snapshot_json"), Snapshot.class),
                    read(r.getString("result_json"), Draft.class),
                    r.getString("model_name"),
                    (Integer) r.getObject("input_tokens"),
                    (Integer) r.getObject("output_tokens")),
            project,
            id)
        .stream()
        .findFirst()
        .orElse(null);
  }

  public boolean retry(long project, long id, long version) {
    return db.update(
            "UPDATE research_reports SET"
                + " status='QUEUED',attempt_count=0,lease_token=NULL,lease_until=NULL,next_run_at=CURRENT_TIMESTAMP(3),error_message=NULL,version=version+1"
                + " WHERE project_id=? AND id=? AND version=? AND status='FAILED'",
            project,
            id,
            version)
        == 1;
  }

  public Job claim() {
    db.update(
        "UPDATE research_reports SET"
            + " status='FAILED',error_message='处理次数已达上限，可手动重试',version=version+1 WHERE"
            + " status='RUNNING' AND lease_until<CURRENT_TIMESTAMP(3) AND attempt_count>=3");
    var candidates =
        db.queryForList(
            "SELECT id FROM research_reports WHERE attempt_count<3 AND ((status='QUEUED' AND"
                + " next_run_at<=CURRENT_TIMESTAMP(3)) OR (status='RUNNING' AND"
                + " lease_until<CURRENT_TIMESTAMP(3))) ORDER BY id LIMIT 1",
            Long.class);
    if (candidates.isEmpty()) return null;
    long id = candidates.getFirst();
    // 多个 Worker 可能看到同一个候选 ID。
    // 只有条件更新成功的一方能拿到租约；随后提交结果还要出示这次生成的 token。
    String token = UUID.randomUUID().toString();
    int changed =
        db.update(
            "UPDATE research_reports SET"
                + " status='RUNNING',attempt_count=attempt_count+1,lease_token=?,lease_until=TIMESTAMPADD(SECOND,150,CURRENT_TIMESTAMP(3)),error_message=NULL,version=version+1"
                + " WHERE id=? AND attempt_count<3 AND ((status='QUEUED' AND"
                + " next_run_at<=CURRENT_TIMESTAMP(3)) OR (status='RUNNING' AND"
                + " lease_until<CURRENT_TIMESTAMP(3)))",
            token,
            id);
    if (changed != 1) return null;
    return db.queryForObject(
        "SELECT snapshot_json,attempt_count FROM research_reports WHERE id=? AND lease_token=?",
        (r, n) -> new Job(id, token, r.getString(1), r.getInt(2)),
        id,
        token);
  }

  public boolean complete(Job job, Generated result) {
    return db.update(
            "UPDATE research_reports SET"
                + " status='COMPLETED',result_json=?,model_name=?,input_tokens=?,output_tokens=?,lease_token=NULL,lease_until=NULL,error_message=NULL,version=version+1"
                + " WHERE id=? AND lease_token=? AND status='RUNNING' AND"
                + " lease_until>CURRENT_TIMESTAMP(3)",
            write(result.draft()),
            result.model(),
            result.inputTokens(),
            result.outputTokens(),
            job.id(),
            job.token())
        == 1;
  }

  public boolean fail(Job job, String message, boolean retryable) {
    // 临时失败且仍有尝试次数就重新排队。更新条件会核验租约，防止旧 Worker 把后来一次执行的结果改成失败。
    String status = retryable && job.attempts() < 3 ? "QUEUED" : "FAILED";
    return db.update(
            "UPDATE research_reports SET"
                + " status=?,error_message=?,next_run_at=TIMESTAMPADD(SECOND,?,CURRENT_TIMESTAMP(3)),lease_token=NULL,lease_until=NULL,version=version+1"
                + " WHERE id=? AND lease_token=? AND status='RUNNING' AND"
                + " lease_until>CURRENT_TIMESTAMP(3)",
            status,
            message,
            10 * job.attempts(),
            job.id(),
            job.token())
        == 1;
  }

  public String write(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (Exception e) {
      throw new IllegalStateException("报告数据序列化失败", e);
    }
  }

  public <T> T read(String value, Class<T> type) {
    if (value == null) return null;
    try {
      return json.readValue(value, type);
    } catch (Exception e) {
      throw new IllegalStateException("报告数据读取失败", e);
    }
  }
}
