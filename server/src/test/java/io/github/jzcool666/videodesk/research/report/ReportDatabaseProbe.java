// 报告模块的数据库验收入口。读 main 里的事务和断言，对照冻结证据、生成任务和修订记录的落库结果。
package io.github.jzcool666.videodesk.research.report;

import static io.github.jzcool666.videodesk.research.report.ReportModels.*;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

/** Opt-in fixture runner. Run only with the application stopped and no pending reports. */
public class ReportDatabaseProbe {
  static void check(boolean value, String name) {
    if (!value) throw new AssertionError(name);
    System.out.println("PASS " + name);
  }

  public static void main(String[] args) throws Exception {
    if (!Arrays.asList(args).contains("--local-fixtures"))
      throw new IllegalArgumentException("Explicit --local-fixtures flag required");
    var source =
        new DriverManagerDataSource(
            System.getenv("DB_URL"), System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
    var db = new JdbcTemplate(source);
    var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
    check(
        db.queryForObject(
                "SELECT COUNT(*) FROM research_reports WHERE status IN ('QUEUED','RUNNING')",
                Long.class)
            == 0,
        "no unrelated pending report may be claimed");
    var repo = new ReportRepository(db, new ObjectMapper().findAndRegisterModules());
    var service = new ReportService(null, repo, new ReportReviewRepository(db, repo));
    String marker = "report_probe_" + UUID.randomUUID().toString().substring(0, 8);
    db.update(
        "INSERT INTO users(username,password,nickname) VALUES(?,'not-a-login-hash','Report"
            + " fixture')",
        marker);
    long user = db.queryForObject("SELECT id FROM users WHERE username=?", Long.class, marker);
    long project = 0, media = 0;
    try {
      db.update(
          "INSERT INTO research_projects(owner_id,name,question) VALUES(?,'Report fixture','What"
              + " does the quote support?')",
          user);
      project =
          db.queryForObject("SELECT id FROM research_projects WHERE owner_id=?", Long.class, user);
      db.update(
          "INSERT INTO media_files(user_id,filename,status,file_path)"
              + " VALUES(?,'fixture.mp4','COMPLETED','local-report-fixture')",
          user);
      media = db.queryForObject("SELECT id FROM media_files WHERE user_id=?", Long.class, user);
      io.github.jzcool666.videodesk.analysis.AnalysisTimingDatabaseChecks.run(db, media);
      io.github.jzcool666.videodesk.parsing.ArchitectureDatabaseChecks.run(db, media);
      db.update(
          "INSERT INTO research_project_media(project_id,media_id) VALUES(?,?)", project, media);
      db.update(
          "INSERT INTO"
              + " research_evidence(project_id,media_id,start_ms,end_ms,source_type,quote_text,quote_hash,note)"
              + " VALUES(?,?,0,60000,'ASR','Original frozen quote',?,'Original note')",
          project,
          media,
          "a".repeat(64));
      long card =
          db.queryForObject(
              "SELECT id FROM research_evidence WHERE project_id=?", Long.class, project);
      final long p = project;
      Submit input = new Submit(UUID.randomUUID().toString(), List.of(new EvidenceRef(card, 0L)));
      try {
        tx.execute(s -> service.submit(user, p, input));
        throw new AssertionError("unconfirmed accepted");
      } catch (BusinessException expected) {
        check(
            expected.errorCode() == ErrorCode.CONFLICT, "unconfirmed evidence rejected atomically");
      }
      db.update("UPDATE research_evidence SET confirmed=TRUE WHERE id=?", card);
      var pool = Executors.newFixedThreadPool(6);
      List<Future<Summary>> results = new ArrayList<>();
      try {
        for (int i = 0; i < 6; i++)
          results.add(pool.submit(() -> tx.execute(s -> service.submit(user, p, input))));
      } finally {
        pool.shutdown();
      }
      Set<Long> ids = new HashSet<>();
      for (var result : results) ids.add(result.get(15, TimeUnit.SECONDS).id());
      check(ids.size() == 1, "six concurrent submissions create one task");
      long report = ids.iterator().next();
      try {
        tx.execute(
            s ->
                service.submit(
                    user, p, new Submit(input.requestKey(), List.of(new EvidenceRef(card, 1L)))));
        throw new AssertionError("conflicting key accepted");
      } catch (BusinessException expected) {
        check(
            expected.errorCode() == ErrorCode.CONFLICT,
            "request key cannot be reused for different versions");
      }
      db.update(
          "UPDATE research_evidence SET note='Changed after"
              + " submit',version=version+1,confirmed=FALSE WHERE id=?",
          card);
      check(
          tx.execute(s -> service.submit(user, p, input)).id() == report,
          "lost-response replay ignores later evidence changes");
      Detail frozen = repo.detail(project, report);
      check(
          frozen.snapshot().evidence().getFirst().card().note().equals("Original note")
              && frozen.snapshot().evidence().getFirst().card().version() == 0,
          "snapshot is immutable after card edit");
      db.update("DELETE FROM research_evidence WHERE id=?", card);
      db.update("DELETE FROM research_project_media WHERE project_id=?", project);
      check(
          repo.detail(project, report)
              .snapshot()
              .evidence()
              .getFirst()
              .card()
              .quote()
              .equals("Original frozen quote"),
          "report survives source card deletion");
      try {
        db.update("DELETE FROM media_files WHERE id=?", media);
        throw new AssertionError("referenced media deleted");
      } catch (org.springframework.dao.DataIntegrityViolationException expected) {
        check(true, "historical report pins source media");
      }
      Job old = repo.claim();
      check(old != null && old.id() == report && old.attempts() == 1, "durable queue claimed once");
      check(repo.claim() == null, "unexpired running job cannot be claimed again");
      db.update(
          "UPDATE research_reports SET lease_until=TIMESTAMPADD(SECOND,-1,CURRENT_TIMESTAMP(3))"
              + " WHERE id=?",
          report);
      Job recovered = repo.claim();
      check(
          recovered != null && !recovered.token().equals(old.token()) && recovered.attempts() == 2,
          "expired lease recovers with new fencing token");
      Draft draft =
          new Draft(
              "Fixture report",
              List.of(
                  new Section(
                      "Findings", List.of(new Claim("Frozen evidence only", List.of(card))))),
              List.of("Synthetic test"));
      Generated generated = new Generated(draft, "fixture-only", 10, 20);
      check(
          !repo.complete(old, generated) && !repo.fail(old, "old failure", true),
          "late executor cannot publish or fail recovered task");
      check(
          repo.complete(recovered, generated) && !repo.complete(recovered, generated),
          "current executor commits result once");
      check(
          repo.detail(project, report).result().title().equals("Fixture report"),
          "structured result persists and reloads");
      ReportReviewDatabaseChecks.run(db, tx, repo, user, project, report);
      db.update(
          "UPDATE research_reports SET"
              + " status='RUNNING',attempt_count=3,lease_token='expired',lease_until=TIMESTAMPADD(SECOND,-1,CURRENT_TIMESTAMP(3))"
              + " WHERE id=?",
          report);
      check(
          repo.claim() == null && repo.summary(project, report).status().equals("FAILED"),
          "exhausted expired task becomes visible failure");
      long version = repo.summary(project, report).version();
      check(
          tx.execute(s -> service.retry(user, p, report, version)).status().equals("QUEUED"),
          "explicit retry retains frozen input");
      check(!repo.retry(project, report, version), "stale retry cannot reset an active task");
      Job retry = repo.claim();
      check(retry.attempts() == 1, "explicit retry starts bounded attempt counter");
      check(
          repo.fail(retry, "Transient test", true)
              && repo.summary(project, report).status().equals("QUEUED"),
          "transient failure schedules bounded retry");
      check(repo.claim() == null, "backoff prevents immediate retry");
      db.update("UPDATE research_reports SET next_run_at=CURRENT_TIMESTAMP(3) WHERE id=?", report);
      Job finalJob = repo.claim();
      check(
          repo.fail(finalJob, "Rejected fixture", false)
              && repo.summary(project, report).status().equals("FAILED"),
          "nonretryable rejection ends task");
      System.out.println("ALL REPORT DATABASE CHECKS PASSED");
    } finally {
      if (project != 0) {
        db.update(
            "DELETE FROM research_report_revisions WHERE report_id IN (SELECT id FROM"
                + " research_reports WHERE project_id=?)",
            project);
        db.update(
            "DELETE FROM research_report_media WHERE report_id IN (SELECT id FROM research_reports"
                + " WHERE project_id=?)",
            project);
        db.update("DELETE FROM research_reports WHERE project_id=?", project);
        db.update("DELETE FROM research_evidence WHERE project_id=?", project);
        db.update("DELETE FROM research_project_media WHERE project_id=?", project);
        db.update("DELETE FROM research_projects WHERE id=?", project);
      }
      if (media != 0) db.update("DELETE FROM media_files WHERE id=?", media);
      db.update("DELETE FROM users WHERE id=?", user);
    }
  }
}
